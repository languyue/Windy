package com.zj.client.handler.pipeline.executer.trigger.strategy;

import com.zj.client.config.GlobalEnvConfig;
import com.zj.client.handler.pipeline.build.maven.JavaMavenBuilder;
import com.zj.client.handler.pipeline.deploy.DeployFactory;
import com.zj.client.handler.pipeline.deploy.DeployModeContext;
import com.zj.client.handler.pipeline.deploy.IDeployMode;
import com.zj.client.handler.pipeline.deploy.jar.JarDeployContext;
import com.zj.client.handler.pipeline.deploy.k8s.K8sDeployContext;
import com.zj.client.handler.pipeline.executer.trigger.INodeTrigger;
import com.zj.client.handler.pipeline.executer.vo.QueryResponseModel;
import com.zj.client.utils.MavenMetadataUtils;
import com.zj.common.enums.ExecuteType;
import com.zj.common.utils.GitUtils;
import com.zj.contract.model.pipeline.DeployParams;
import com.zj.contract.model.pipeline.K8SAccessParams;
import com.zj.contract.model.pipeline.SSHParams;
import com.zj.contract.model.pipeline.ServiceConfig;
import com.zj.contract.model.pipeline.node.DeployContext;
import com.zj.contract.model.pipeline.node.RefreshContext;
import com.zj.contract.model.pipeline.node.TaskNode;
import com.zj.contract.support.enums.DeployType;
import com.zj.contract.support.exception.ExecuteException;
import lombok.extern.slf4j.Slf4j;
import okhttp3.Credentials;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.ResourceUtils;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;

/**
 * Jar部署处理
 *
 * @author guyuelan
 * @since 2023/5/8
 */
@Slf4j
@Component
public class DeployTrigger implements INodeTrigger<DeployContext> {
    private final DeployFactory deployFactory;
    private final GlobalEnvConfig globalEnvConfig;
    private final OkHttpClient downloadClient = new OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .build();

    private final Map<Integer, BiFunction<DeployContext, TaskNode, DeployModeContext>> functionMap =
            new HashMap<>();
    private List<String> templateShell = new ArrayList<>();

    public DeployTrigger(DeployFactory deployFactory, GlobalEnvConfig globalEnvConfig) {
        this.deployFactory = deployFactory;
        this.globalEnvConfig = globalEnvConfig;
        functionMap.put(DeployType.SSH.getType(), this::buildSSHContext);
        functionMap.put(DeployType.K8S.getType(), this::buildK8SContext);
        try {
            URL resourceURL = ResourceUtils.getURL("classpath:start.sh");
            try (InputStream inputStream = resourceURL.openStream()) {
                templateShell = IOUtils.readLines(inputStream, StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            log.warn("load template sh file error", e);
        }
    }

    @Override
    public ExecuteType type() {
        return ExecuteType.DEPLOY;
    }

    @Override
    public void triggerRun(DeployContext context, TaskNode taskNode) {
        if (Objects.isNull(context) || Objects.isNull(context.getParams())) {
            throw new ExecuteException("部署环境参数准备失败，请检查目标环境配置及端口段设置");
        }
        log.info("start run deploy recordId={} envId={} deployType={} imageName={} artifactId={}",
                taskNode.getRecordId(), context.getEnvId(), context.getDeployType(),
                context.getImageName(), context.getArtifactId());
        BiFunction<DeployContext, TaskNode, DeployModeContext> function =
                functionMap.get(context.getDeployType());
        if (Objects.isNull(function)) {
            throw new ExecuteException("can not find deploy type");
        }
        DeployModeContext deployContext = function.apply(context, taskNode);
        deployContext.setRecordId(taskNode.getRecordId());

        IDeployMode deployMode = deployFactory.getDeployMode(context.getDeployType());
        deployMode.deploy(deployContext);
    }

    @Override
    public QueryResponseModel queryStatus(RefreshContext refreshContext, TaskNode taskNode) {
        return deployFactory.getDeployStatus(taskNode.getRecordId());
    }

    private DeployModeContext buildSSHContext(DeployContext context, TaskNode taskNode) {
        SSHParams sshParams = context.getParams().getSshParams();
        String localPath = StringUtils.isNotBlank(context.getArtifactId())
                ? prepareArtifactDeployDir(context, taskNode)
                : context.getBuildFilePath();
        return JarDeployContext.builder().sshUser(sshParams.getUser()).sshPassword(sshParams.getPassword())
                .remotePath(sshParams.getRemotePath()).sshIp(sshParams.getSshIp()).sshPort(sshParams.getSshPort())
                .localPath(localPath).servicePort(context.getServerPort())
                .envVars(context.getParams().getEnvVars()).build();
    }

    private DeployModeContext buildK8SContext(DeployContext context, TaskNode taskNode) {
        if (StringUtils.isNotBlank(context.getArtifactId())) {
            throw new ExecuteException("K8S 部署暂不支持 JAR 制品");
        }
        String serviceName = GitUtils.getServiceFromUrl(context.getGitUrl());
        DeployParams deployParams = context.getParams();
        K8SAccessParams k8SAccessParams = deployParams.getK8SAccessParams();
        ServiceConfig serviceConfig = deployParams.getServiceConfig();
        return K8sDeployContext.builder().serviceConfig(serviceConfig).k8SAccessParams(k8SAccessParams)
                .serviceName(serviceName).envVars(deployParams.getEnvVars()).build();
    }

    /**
     * 准备制品部署目录：下载制品、校验SHA-256并生成启动脚本
     */
    private String prepareArtifactDeployDir(DeployContext context, TaskNode taskNode) {
        if (StringUtils.isBlank(context.getArtifactRepoUrl())) {
            throw new ExecuteException("制品仓库地址为空，无法下载制品");
        }
        if (StringUtils.isBlank(taskNode.getHistoryId())) {
            throw new ExecuteException("部署节点缺少执行历史ID");
        }
        String fileName = resolveArtifactFileName(context);
        File deployDir = new File(globalEnvConfig.getArtifactDeployWorkspace(taskNode.getHistoryId(),
                context.getArtifactId()));
        if (!deployDir.exists() && !deployDir.mkdirs()) {
            throw new ExecuteException("创建制品部署目录失败: " + deployDir.getAbsolutePath());
        }
        File localFile = new File(deployDir, fileName);
        downloadArtifact(context, localFile);
        verifyDigest(context, localFile);
        createStartSh(deployDir, fileName);
        return deployDir.getAbsolutePath();
    }

    private void downloadArtifact(DeployContext context, File localFile) {
        String url = context.getArtifactRepoUrl();
        log.info("start download artifact url={} local={}", url, localFile.getAbsolutePath());
        DownloadAttempt attempt = attemptDownload(context, url, localFile);
        if (attempt.successful) {
            return;
        }
        if (attempt.statusCode == 404) {
            //兼容历史制品记录的固定 SNAPSHOT 地址：唯一快照仓库实际存储带时间戳的文件名
            String resolvedUrl = resolveSnapshotArtifactUrl(context, url);
            if (StringUtils.isNotBlank(resolvedUrl) && !resolvedUrl.equals(url)) {
                log.info("snapshot artifact url resolved from={} to={}", url, resolvedUrl);
                DownloadAttempt retry = attemptDownload(context, resolvedUrl, localFile);
                if (retry.successful) {
                    return;
                }
                url = resolvedUrl;
                attempt = retry;
            }
        }
        throw new ExecuteException("制品下载失败, HTTP " + attempt.statusCode + ": " + url);
    }

    private DownloadAttempt attemptDownload(DeployContext context, String url, File localFile) {
        Request.Builder builder = new Request.Builder().url(url).get();
        applyBasicAuth(builder, context);
        try (Response response = downloadClient.newCall(builder.build()).execute()) {
            if (!response.isSuccessful()) {
                return DownloadAttempt.failure(response.code());
            }
            ResponseBody body = response.body();
            if (Objects.isNull(body)) {
                throw new ExecuteException("制品下载失败, 响应内容为空");
            }
            try (InputStream inputStream = body.byteStream();
                 FileOutputStream outputStream = new FileOutputStream(localFile)) {
                inputStream.transferTo(outputStream);
            }
            return DownloadAttempt.success();
        } catch (ExecuteException e) {
            throw e;
        } catch (Exception e) {
            throw new ExecuteException("制品下载失败: " + e.getMessage());
        }
    }

    private void applyBasicAuth(Request.Builder builder, DeployContext context) {
        if (StringUtils.isNotBlank(context.getMavenUser())
                && StringUtils.isNotBlank(context.getMavenPassword())) {
            builder.header("Authorization",
                    Credentials.basic(context.getMavenUser(), context.getMavenPassword()));
        }
    }

    /**
     * 从同目录 maven-metadata.xml 解析唯一快照仓库的实际 jar 文件名
     */
    private String resolveSnapshotArtifactUrl(DeployContext context, String artifactUrl) {
        if (StringUtils.isBlank(artifactUrl)) {
            return null;
        }
        int queryIndex = artifactUrl.indexOf('?');
        String cleanUrl = queryIndex >= 0 ? artifactUrl.substring(0, queryIndex) : artifactUrl;
        int slashIndex = cleanUrl.lastIndexOf('/');
        if (slashIndex <= 0 || slashIndex >= cleanUrl.length() - 1) {
            return null;
        }
        String fileName = cleanUrl.substring(slashIndex + 1);
        if (!isSnapshotArtifactFileName(fileName)) {
            return null;
        }
        int dotIndex = fileName.lastIndexOf('.');
        String extension = dotIndex > 0 ? fileName.substring(dotIndex + 1) : "jar";
        String directoryUrl = cleanUrl.substring(0, slashIndex);
        String metadataUrl = directoryUrl + "/maven-metadata.xml";
        Request.Builder builder = new Request.Builder().url(metadataUrl).get();
        applyBasicAuth(builder, context);
        try (Response response = downloadClient.newCall(builder.build()).execute()) {
            ResponseBody body = response.body();
            if (!response.isSuccessful() || Objects.isNull(body)) {
                log.warn("resolve snapshot metadata failed status={} url={}", response.code(),
                        metadataUrl);
                return null;
            }
            String resolvedFileName = MavenMetadataUtils.resolveSnapshotFileName(body.string(), null,
                    null, extension);
            if (StringUtils.isBlank(resolvedFileName)) {
                log.warn("snapshot metadata has no {} version url={}", extension, metadataUrl);
                return null;
            }
            return directoryUrl + "/" + resolvedFileName;
        } catch (Exception e) {
            log.warn("resolve snapshot metadata error url={} message={}", metadataUrl,
                    e.getMessage());
            return null;
        }
    }

    private boolean isSnapshotArtifactFileName(String fileName) {
        int dotIndex = fileName.lastIndexOf('.');
        String baseName = dotIndex > 0 ? fileName.substring(0, dotIndex) : fileName;
        return StringUtils.endsWithIgnoreCase(baseName, "-SNAPSHOT");
    }

    private static final class DownloadAttempt {
        private final boolean successful;
        private final int statusCode;

        private DownloadAttempt(boolean successful, int statusCode) {
            this.successful = successful;
            this.statusCode = statusCode;
        }

        private static DownloadAttempt success() {
            return new DownloadAttempt(true, 200);
        }

        private static DownloadAttempt failure(int statusCode) {
            return new DownloadAttempt(false, statusCode);
        }
    }

  private void verifyDigest(DeployContext context, File localFile) {
        String expected = normalizeDigest(context.getArtifactDigest());
        if (StringUtils.isBlank(expected)) {
            log.warn("artifact digest is empty, skip verify artifactId={}",
                    context.getArtifactId());
            return;
        }
        String actual;
        try {
            actual = sha256Hex(localFile);
        } catch (Exception e) {
            throw new ExecuteException("制品摘要计算失败: " + e.getMessage());
        }
        if (!expected.equalsIgnoreCase(actual)) {
            localFile.delete();
            throw new ExecuteException("制品校验失败, 期望摘要=" + expected + " 实际摘要=" + actual);
        }
        log.info("artifact digest verified artifactId={}", context.getArtifactId());
    }

    private void createStartSh(File deployDir, String jarName) {
        try {
            File destFile = new File(deployDir, "start.sh");
            List<String> commands = new ArrayList<>(
                    Optional.ofNullable(templateShell).orElse(Collections.emptyList()));
            commands.add(String.format(JavaMavenBuilder.SH_COMMAND_FORMAT, jarName));
            FileUtils.writeLines(destFile, StandardCharsets.UTF_8.name(), commands, "\n", true);
            destFile.setExecutable(true);
        } catch (IOException e) {
            throw new ExecuteException("生成启动脚本失败: " + e.getMessage());
        }
    }

    private String resolveArtifactFileName(DeployContext context) {
        if (StringUtils.isNotBlank(context.getArtifactFileName())) {
            return context.getArtifactFileName();
        }
        String repoUrl = context.getArtifactRepoUrl();
        if (StringUtils.isNotBlank(repoUrl)) {
            int queryIndex = repoUrl.indexOf('?');
            String cleanPath = queryIndex >= 0 ? repoUrl.substring(0, queryIndex) : repoUrl;
            int index = cleanPath.lastIndexOf('/');
            if (index >= 0 && index < cleanPath.length() - 1) {
                return cleanPath.substring(index + 1);
            }
        }
        throw new ExecuteException("制品文件名缺失");
    }

    private String normalizeDigest(String digest) {
        if (StringUtils.isBlank(digest)) {
            return null;
        }
        String value = digest.trim();
        if (value.toLowerCase().startsWith("sha256:")) {
            value = value.substring("sha256:".length());
        }
        return value;
    }

    private String sha256Hex(File file) throws IOException, NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream inputStream = new FileInputStream(file)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = inputStream.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        }
        StringBuilder builder = new StringBuilder();
        for (byte item : digest.digest()) {
            builder.append(String.format("%02x", item));
        }
        return builder.toString();
    }
}
