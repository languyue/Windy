package com.zj.client.handler.pipeline.build.maven;

import com.zj.client.handler.pipeline.build.IBuildNotifyListener;
import com.zj.client.service.BuildProcessRegistry;
import com.zj.client.utils.MavenMetadataUtils;
import com.zj.client.utils.ProcessExecutor;
import com.zj.common.entity.WindyConstants;
import com.zj.contract.model.pipeline.node.ArtifactUploadContext;
import com.zj.contract.model.rpc.LocalArtifactUploadResult;
import com.zj.contract.rpc.IMasterCallback;
import com.zj.contract.support.exception.ExecuteException;
import lombok.extern.slf4j.Slf4j;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.maven.model.Model;
import org.apache.maven.model.Parent;
import org.apache.maven.model.io.xpp3.MavenXpp3Reader;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 将构建产出的jar计算摘要并上传到配置的maven仓库（未配置时上传master内置制品库）。
 *
 * <p>上传通过 maven-deploy-plugin 的 deploy-file 目标完成，仓库凭据写入本次构建工作目录下的
 * 临时 settings.xml，用完立即删除，日志中不输出密码。归档结果以 WindyConstants.ARTIFACT_*
 * 键值返回，由制品上传节点上下文回传给master落库</p>
 */
@Slf4j
@Component
public class MavenArtifactArchiver {

  public static final String REPOSITORY_ID = "windy";
  private static final String DEPLOY_PLUGIN =
      "org.apache.maven.plugins:maven-deploy-plugin:3.1.1:deploy-file";
  private static final String JAR_TYPE = "JAR";
  private static final int TAIL_LIMIT = 200;
  private static final int TAIL_SUMMARY_LINES = 30;
  private static final String UPLOADED_MARKER = "Uploaded to " + REPOSITORY_ID + ":";
  private static final String UPLOADING_MARKER = "Uploading to " + REPOSITORY_ID + ":";
  private final IMasterCallback masterCallback;
  private final OkHttpClient repoClient = new OkHttpClient.Builder()
      .connectTimeout(5, TimeUnit.SECONDS)
      .readTimeout(10, TimeUnit.SECONDS)
      .callTimeout(15, TimeUnit.SECONDS)
      .build();

  public MavenArtifactArchiver(IMasterCallback masterCallback) {
    this.masterCallback = masterCallback;
  }

  public Map<String, Object> archive(ArtifactUploadContext context, File jarFile,
      String mavenExecutable, String localRepository, long timeoutMillis,
      IBuildNotifyListener notifyListener, BuildProcessRegistry.BuildProcess cancellation) {
    if (Objects.isNull(jarFile) || !jarFile.isFile()) {
      throw new ExecuteException("构建产物jar不存在，无法归档");
    }
    File pomFile = new File(context.getPomPath());
    Model model = readPom(pomFile);
    String groupId = resolveGroupId(model);
    String artifactId = resolveArtifactId(model);
    String version = resolveVersion(model, context.getVersion());
    boolean snapshot = isSnapshotVersion(version);
    String targetUrl = resolveTargetRepositoryUrl(context, snapshot);
    String fileName = artifactId + "-" + version + ".jar";
    String relativePath =
        groupId.replace('.', '/') + "/" + artifactId + "/" + version + "/" + fileName;
    String repoUrl = stripTrailingSlash(targetUrl) + "/" + relativePath;

    try {
      notifyMessage(notifyListener, "计算制品摘要: " + jarFile.getName());
      String digest = sha256(jarFile);
      long size = jarFile.length();
      if (!snapshot) {
        //Release 仓库禁止覆盖同版本制品，先探查远端是否已存在，避免直接上传触发 409
        String localSha1 = digestHex(jarFile, "SHA-1");
        ExistingArtifact existing = checkExistingArtifact(repoUrl, localSha1, context);
        if (existing == ExistingArtifact.SAME) {
          notifyMessage(notifyListener, "制品已存在于仓库且内容一致，跳过上传: " + repoUrl);
          log.info("artifact already exists with same digest, skip upload serviceName={} repoUrl={}",
              context.getServiceName(), repoUrl);
          return toArtifactContext(version, digest, size, repoUrl, relativePath, fileName, groupId,
              artifactId);
        }
        if (existing == ExistingArtifact.CONFLICT) {
          throw new ExecuteException("制品版本 " + version
              + " 已存在于仓库且内容不一致，Release 仓库不允许覆盖，请升级版本号或使用 SNAPSHOT 版本: "
              + repoUrl);
        }
      }

      File settingsFile = new File(pomFile.getParentFile(),
          ".windy-archive-settings-" + System.currentTimeMillis() + ".xml");
      AtomicReference<String> uploadedUrl = new AtomicReference<>();
      try {
        writeSettings(settingsFile, context.getMavenUser(), context.getMavenPassword());
        notifyMessage(notifyListener, "上传制品到maven仓库: " + repoUrl);
        List<String> command = buildDeployCommand(mavenExecutable, localRepository, jarFile,
            groupId, artifactId, version, targetUrl, settingsFile);
        ProcessExecutor.Result result = ProcessExecutor.execute(command, pomFile.getParentFile(),
            null, timeoutMillis, message -> {
              String uploaded = parseUploadedJarUrl(message);
              if (StringUtils.isNotBlank(uploaded)) {
                uploadedUrl.set(uploaded);
              }
              notifyMessage(notifyListener, message);
            }, cancellation, TAIL_LIMIT);
        if (result.isCancelled()) {
          throw new ExecuteException("制品归档已取消");
        }
        if (result.isTimedOut()) {
          throw new ExecuteException("制品归档超时");
        }
        if (!result.isSuccess()) {
          String tail = result.tailSummary(TAIL_SUMMARY_LINES);
          log.warn("deploy artifact failed serviceName={} repoUrl={} exitCode={}\n{}",
              context.getServiceName(), repoUrl, result.getExitCode(), tail);
          if (isSnapshotPolicyRejected(tail)) {
            throw new ExecuteException("制品版本 " + version + " 为快照版本，但目标仓库（"
                + stripTrailingSlash(targetUrl)
                + "）版本策略不允许上传 SNAPSHOT，请在【系统管理 → 制品仓库】中单独配置 Snapshot 仓库地址");
          }
          if (isRedeployConflict(tail)) {
            throw new ExecuteException("制品版本 " + version
                + " 已存在于仓库且不允许覆盖（HTTP 409），请升级版本号或使用 SNAPSHOT 版本");
          }
          throw new ExecuteException("制品归档失败, exitCode=" + result.getExitCode());
        }
      } finally {
        FileUtils.deleteQuietly(settingsFile);
      }

      String finalRepoUrl = StringUtils.defaultIfBlank(uploadedUrl.get(), repoUrl);
      if (snapshot && isFixedSnapshotUrl(finalRepoUrl, fileName)) {
        //唯一快照仓库实际存储带时间戳的文件名，固定 SNAPSHOT 地址下载会 404，需按元数据解析
        String resolvedUrl = resolveSnapshotArtifactUrl(targetUrl, groupId, artifactId, version,
            context);
        if (StringUtils.isNotBlank(resolvedUrl)) {
          finalRepoUrl = resolvedUrl;
        } else {
          log.warn("snapshot artifact url not resolved, keep={} serviceName={}", finalRepoUrl,
              context.getServiceName());
        }
      }
      String baseUrl = stripTrailingSlash(targetUrl) + "/";
      String finalFilePath = finalRepoUrl.startsWith(baseUrl)
          ? finalRepoUrl.substring(baseUrl.length()) : relativePath;
      String finalFileName = finalRepoUrl.contains("/")
          ? finalRepoUrl.substring(finalRepoUrl.lastIndexOf('/') + 1) : fileName;
      notifyMessage(notifyListener, "制品归档成功: " + finalRepoUrl);
      log.info("archive artifact success serviceName={} repoUrl={}", context.getServiceName(),
          finalRepoUrl);
      return toArtifactContext(version, digest, size, finalRepoUrl, finalFilePath, finalFileName,
          groupId, artifactId);
    } catch (IOException e) {
      throw new ExecuteException("制品归档失败: " + e.getMessage());
    }
  }

  private boolean isSnapshotVersion(String version) {
    return StringUtils.endsWithIgnoreCase(version, "-SNAPSHOT");
  }

  private String resolveTargetRepositoryUrl(ArtifactUploadContext context, boolean snapshot) {
    if (snapshot) {
      return StringUtils.defaultIfBlank(context.getMavenSnapshotUrl(), context.getMavenUrl());
    }
    return context.getMavenUrl();
  }

  /**
   * 探查 Release 仓库中是否已存在目标坐标的制品：读取远端 .sha1 校验文件与本地比对
   */
  private ExistingArtifact checkExistingArtifact(String repoUrl, String localSha1,
      ArtifactUploadContext context) {
    String sha1Url = repoUrl + ".sha1";
    Request.Builder builder = new Request.Builder().url(sha1Url).get();
    applyBasicAuth(builder, context.getMavenUser(), context.getMavenPassword());
    try (Response response = repoClient.newCall(builder.build()).execute()) {
      int statusCode = response.code();
      if (statusCode == 404) {
        return ExistingArtifact.NONE;
      }
      if (statusCode < 200 || statusCode >= 300 || Objects.isNull(response.body())) {
        log.debug("probe existing artifact status={} url={}", statusCode, sha1Url);
        return ExistingArtifact.UNKNOWN;
      }
      String body = response.body().string().trim();
      String remoteSha1 = body.isEmpty() ? "" : body.split("\\s+")[0];
      if (StringUtils.isBlank(remoteSha1)) {
        return ExistingArtifact.UNKNOWN;
      }
      return remoteSha1.equalsIgnoreCase(localSha1) ? ExistingArtifact.SAME
          : ExistingArtifact.CONFLICT;
    } catch (IOException | IllegalArgumentException e) {
      log.warn("probe existing artifact error url={} message={}", sha1Url, e.getMessage());
      return ExistingArtifact.UNKNOWN;
    }
  }

  private boolean isFixedSnapshotUrl(String url, String fixedFileName) {
    if (StringUtils.isBlank(url)) {
      return true;
    }
    int queryIndex = url.indexOf('?');
    String cleanPath = queryIndex >= 0 ? url.substring(0, queryIndex) : url;
    int slashIndex = cleanPath.lastIndexOf('/');
    String name = slashIndex >= 0 ? cleanPath.substring(slashIndex + 1) : cleanPath;
    return StringUtils.equals(name, fixedFileName);
  }

  /**
   * 解析唯一快照仓库中该 SNAPSHOT 版本的实际下载地址（maven-metadata.xml 中的时间戳文件名）
   */
  private String resolveSnapshotArtifactUrl(String targetUrl, String groupId, String artifactId,
      String version, ArtifactUploadContext context) {
    String directoryUrl = stripTrailingSlash(targetUrl) + "/" + groupId.replace('.', '/') + "/"
        + artifactId + "/" + version;
    String metadataUrl = directoryUrl + "/maven-metadata.xml";
    Request.Builder builder = new Request.Builder().url(metadataUrl).get();
    applyBasicAuth(builder, context.getMavenUser(), context.getMavenPassword());
    try (Response response = repoClient.newCall(builder.build()).execute()) {
      if (!response.isSuccessful() || Objects.isNull(response.body())) {
        log.warn("resolve snapshot metadata failed status={} url={}", response.code(), metadataUrl);
        return null;
      }
      String snapshotFileName = MavenMetadataUtils.resolveSnapshotFileName(
          response.body().string(), artifactId, version, "jar");
      if (StringUtils.isBlank(snapshotFileName)) {
        log.warn("snapshot metadata has no jar version url={}", metadataUrl);
        return null;
      }
      return directoryUrl + "/" + snapshotFileName;
    } catch (IOException | IllegalArgumentException e) {
      log.warn("resolve snapshot metadata error url={} message={}", metadataUrl, e.getMessage());
      return null;
    }
  }

  private void applyBasicAuth(Request.Builder builder, String user, String password) {
    if (StringUtils.isBlank(user)) {
      return;
    }
    String credential = user + ":" + StringUtils.defaultString(password);
    builder.header("Authorization", "Basic " + Base64.getEncoder()
        .encodeToString(credential.getBytes(StandardCharsets.UTF_8)));
  }

  private String parseUploadedJarUrl(String message) {
    if (StringUtils.isBlank(message)) {
      return null;
    }
    String marker = UPLOADED_MARKER;
    int idx = message.indexOf(marker);
    if (idx < 0) {
      marker = UPLOADING_MARKER;
      idx = message.indexOf(marker);
    }
    if (idx < 0) {
      return null;
    }
    String rest = message.substring(idx + marker.length()).trim();
    int space = rest.indexOf(' ');
    String url = space > 0 ? rest.substring(0, space) : rest;
    return url.startsWith("http") && url.endsWith(".jar") ? url : null;
  }

  private boolean isRedeployConflict(String tail) {
    if (StringUtils.isBlank(tail)) {
      return false;
    }
    String lower = tail.toLowerCase(Locale.ROOT);
    return lower.contains("asset already exists") || lower.contains("status code: 409");
  }

  private boolean isSnapshotPolicyRejected(String tail) {
    if (StringUtils.isBlank(tail)) {
      return false;
    }
    String lower = tail.toLowerCase(Locale.ROOT);
    return lower.contains("version policy") && lower.contains("does not allow version");
  }

  private enum ExistingArtifact {
    NONE, SAME, CONFLICT, UNKNOWN
  }

  /**
   * 未配置maven仓库时将制品上传到master内置制品库
   */
  public Map<String, Object> archiveToLocalStore(ArtifactUploadContext context, File jarFile,
      IBuildNotifyListener notifyListener) {
    if (Objects.isNull(jarFile) || !jarFile.isFile()) {
      throw new ExecuteException("构建产物jar不存在，无法归档");
    }
    File pomFile = new File(context.getPomPath());
    Model model = readPom(pomFile);
    String groupId = resolveGroupId(model);
    String artifactId = resolveArtifactId(model);
    String version = resolveVersion(model, context.getVersion());
    String fileName = artifactId + "-" + version + ".jar";
    try {
      notifyMessage(notifyListener, "计算制品摘要: " + jarFile.getName());
      String digest = sha256(jarFile);
      long size = jarFile.length();
      notifyMessage(notifyListener, "上传制品到内置制品库: " + fileName);
      LocalArtifactUploadResult uploadResult = masterCallback.uploadLocalArtifact(
          context.getServiceName(), fileName, digest, jarFile);
      if (Objects.isNull(uploadResult) || StringUtils.isBlank(uploadResult.getRepoUrl())) {
        throw new ExecuteException("上传制品到内置制品库失败");
      }
      String filePath = StringUtils.defaultIfBlank(uploadResult.getFilePath(), fileName);
      notifyMessage(notifyListener, "制品归档成功: " + uploadResult.getRepoUrl());
      log.info("archive artifact to local store success serviceName={} repoUrl={}",
          context.getServiceName(), uploadResult.getRepoUrl());
      return toArtifactContext(version, digest, size, uploadResult.getRepoUrl(), filePath,
          fileName, groupId, artifactId);
    } catch (IOException e) {
      throw new ExecuteException("制品归档失败: " + e.getMessage());
    }
  }

  private Map<String, Object> toArtifactContext(String version, String digest, long size,
      String repoUrl, String filePath, String fileName, String groupId, String artifactId) {
    Map<String, Object> context = new HashMap<>();
    context.put(WindyConstants.ARTIFACT_VERSION, version);
    context.put(WindyConstants.ARTIFACT_TYPE, JAR_TYPE);
    context.put(WindyConstants.ARTIFACT_DIGEST, digest);
    context.put(WindyConstants.ARTIFACT_SIZE, size);
    context.put(WindyConstants.ARTIFACT_REPO_URL, repoUrl);
    context.put(WindyConstants.ARTIFACT_FILE_PATH, filePath);
    context.put(WindyConstants.ARTIFACT_FILE_NAME, fileName);
    context.put(WindyConstants.ARTIFACT_GROUP_ID, groupId);
    context.put(WindyConstants.ARTIFACT_ARTIFACT_ID, artifactId);
    return context;
  }

  private void notifyMessage(IBuildNotifyListener notifyListener, String message) {
    if (Objects.nonNull(notifyListener)) {
      notifyListener.notifyMessage(message);
    }
  }

  private List<String> buildDeployCommand(String mavenExecutable, String localRepository,
      File jarFile, String groupId, String artifactId, String version, String mavenUrl,
      File settingsFile) {
    List<String> command = new ArrayList<>();
    command.add(mavenExecutable);
    command.add("-B");
    command.add("-ntp");
    command.add("-Dmaven.repo.local=" + localRepository);
    command.add(DEPLOY_PLUGIN);
    command.add("-Dfile=" + jarFile.getAbsolutePath());
    command.add("-DgroupId=" + groupId);
    command.add("-DartifactId=" + artifactId);
    command.add("-Dversion=" + version);
    command.add("-Dpackaging=jar");
    command.add("-DrepositoryId=" + REPOSITORY_ID);
    command.add("-Durl=" + mavenUrl);
    command.add("-DgeneratePom=false");
    command.add("-s");
    command.add(settingsFile.getAbsolutePath());
    return command;
  }

  private void writeSettings(File settingsFile, String user, String password) throws IOException {
    String settings = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
        + "<settings>\n"
        + "  <servers>\n"
        + "    <server>\n"
        + "      <id>" + REPOSITORY_ID + "</id>\n"
        + "      <username>" + escapeXml(user) + "</username>\n"
        + "      <password>" + escapeXml(password) + "</password>\n"
        + "    </server>\n"
        + "  </servers>\n"
        + "</settings>\n";
    FileUtils.writeStringToFile(settingsFile, settings, StandardCharsets.UTF_8.name());
  }

  private static String escapeXml(String value) {
    if (Objects.isNull(value)) {
      return "";
    }
    return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;").replace("'", "&apos;");
  }

  private Model readPom(File pomFile) {
    if (!pomFile.isFile()) {
      throw new ExecuteException("pom文件不存在: " + pomFile.getAbsolutePath());
    }
    try (Reader reader = new InputStreamReader(new FileInputStream(pomFile),
        StandardCharsets.UTF_8)) {
      return new MavenXpp3Reader().read(reader);
    } catch (Exception e) {
      throw new ExecuteException("解析pom失败: " + e.getMessage());
    }
  }

  private String resolveGroupId(Model model) {
    String groupId = model.getGroupId();
    if (StringUtils.isBlank(groupId)) {
      Parent parent = model.getParent();
      groupId = Objects.nonNull(parent) ? parent.getGroupId() : null;
    }
    if (StringUtils.isBlank(groupId)) {
      throw new ExecuteException("无法解析制品groupId");
    }
    return groupId.trim();
  }

  private String resolveArtifactId(Model model) {
    String artifactId = model.getArtifactId();
    if (StringUtils.isBlank(artifactId)) {
      throw new ExecuteException("无法解析制品artifactId");
    }
    return artifactId.trim();
  }

  private String resolveVersion(Model model, String versionOverride) {
    Properties properties = model.getProperties();
    String revision = Objects.nonNull(properties) ? properties.getProperty("revision") : null;
    String version = firstNonBlank(versionOverride, model.getVersion(),
        Objects.nonNull(model.getParent()) ? model.getParent().getVersion() : null, revision);
    if (StringUtils.isBlank(version)) {
      throw new ExecuteException("无法解析制品版本");
    }
    String resolvedVersion = firstNonBlank(versionOverride, version);
    String projectVersion = firstNonBlank(model.getVersion(), resolvedVersion);
    String result = version
        .replace("${revision}", StringUtils.defaultString(firstNonBlank(versionOverride, revision, resolvedVersion)))
        .replace("${project.version}", StringUtils.defaultString(projectVersion))
        .replace("${version}", StringUtils.defaultString(resolvedVersion))
        .replace("${project.artifactId}", StringUtils.defaultString(model.getArtifactId()))
        .replace("${artifactId}", StringUtils.defaultString(model.getArtifactId()));
    if (StringUtils.isBlank(result) || result.contains("${")) {
      throw new ExecuteException("无法解析制品版本: " + version);
    }
    return result.trim();
  }

  private static String firstNonBlank(String... values) {
    for (String value : values) {
      if (StringUtils.isNotBlank(value)) {
        return value;
      }
    }
    return null;
  }

  private static String stripTrailingSlash(String url) {
    String result = url.trim();
    while (result.endsWith("/")) {
      result = result.substring(0, result.length() - 1);
    }
    return result;
  }

  private static String sha256(File file) throws IOException {
    return "sha256:" + digestHex(file, "SHA-256");
  }

  private static String digestHex(File file, String algorithm) throws IOException {
    try {
      MessageDigest digest = MessageDigest.getInstance(algorithm);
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
    } catch (NoSuchAlgorithmException e) {
      throw new IOException("不支持摘要算法: " + algorithm, e);
    }
  }
}
