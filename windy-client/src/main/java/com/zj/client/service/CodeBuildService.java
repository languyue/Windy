package com.zj.client.service;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.async.ResultCallback.Adapter;
import com.github.dockerjava.api.command.BuildImageResultCallback;
import com.github.dockerjava.api.exception.DockerException;
import com.github.dockerjava.api.model.AuthConfig;
import com.github.dockerjava.api.model.AuthConfigurations;
import com.github.dockerjava.api.model.PushResponseItem;
import com.zj.client.config.DockerClientHolder;
import com.zj.client.config.GlobalEnvConfig;
import com.zj.client.entity.dto.CodeBuildParamDto;
import com.zj.client.handler.pipeline.build.CodeBuildContext;
import com.zj.client.handler.pipeline.build.CodeBuildFactory;
import com.zj.client.handler.pipeline.build.ICodeBuilder;
import com.zj.client.handler.pipeline.executer.notify.PipelineEventFactory;
import com.zj.client.handler.pipeline.executer.vo.PipelineStatusEvent;
import com.zj.client.handler.pipeline.executer.vo.QueryResponseModel;
import com.zj.client.handler.pipeline.git.IGitProcessor;
import com.zj.common.entity.WindyConstants;
import com.zj.common.utils.GitUtils;
import com.zj.contract.model.pipeline.node.TaskNode;
import com.zj.contract.support.enums.DeployType;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.support.exception.ExecuteException;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.eclipse.jgit.api.Git;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.io.File;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

/**
 * 代码构建编排：拉代码 -> 编译产物 -> 构建镜像 -> 收口状态。
 *
 * <p>三个阶段按资源类型分流到不同池：git 拉取是网络 IO、编译按槽位限流并吃 CPU、
 * docker 构建推送是阻塞 IO；上一阶段失败时后续阶段不再执行（失败快停）</p>
 *
 * @author guyuelan
 * @since 2023/3/29
 */
@Slf4j
@Service
public class CodeBuildService {

    public static final int BUILD_SUCCESS = 0;
    public static final String BUILD_SUCCESS_TIPS = "构建成功";
    public static final String SUFFIX = "/";
    public static final String SPLIT_STRING = ":";

    /**
     * 构建日志推送的最小间隔。日志行本身逐条写本地缓存（queryStatus 还在读），
     * 但事件推送按秒合并：一次构建输出几千行，逐行推送会让报文量按 O(n²) 膨胀
     * */
    public static final long NOTIFY_INTERVAL_MILLIS = 1000L;

    /**
     * 本地缓存保留的最大日志行数，同时也是终态上报给 master 的日志窗口
     */
    public static final int MAX_MESSAGE_LINES = 400;

    /**
     * 运行中进度通知只推送尾部若干行：中间态只需要看最新输出，
     * 整包重发 400 行在每秒推送一次时会把通知体积放大几十倍
     */
    public static final int NOTIFY_TAIL_LINES = 100;

    /**
     * 版本号时间戳格式。SimpleDateFormat 不是线程安全的，多个构建并发时 formatter 内部会互相踩，
     * DateTimeFormatter 不可变，可以安全地做静态常量
     * */
    private static final DateTimeFormatter VERSION_FORMATTER =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final IGitProcessor gitProcessor;
    private final Executor buildIoPool;
    private final Executor buildPool;
    private final Executor dockerBuildPool;
    private final GlobalEnvConfig globalEnvConfig;
    private final CodeBuildFactory codeBuildFactory;
    private final BuildProcessRegistry buildProcessRegistry;
    private final DockerClientHolder dockerClientHolder;

    private final Map<String, QueryResponseModel> statusMap = new ConcurrentHashMap<>();

    /**
     * 构建状态只服务于单次节点的轮询，轮询读到终态后就不会再回来，
     * 超过保留期后在构建结束时惰性清理，否则进程长期运行会持续堆积历史构建
     * */
    private static final long STATUS_RETAIN_MILLIS = TimeUnit.HOURS.toMillis(2);
    private final Map<String, Long> statusUpdateTimes = new ConcurrentHashMap<>();

    /**
     * 每个构建记录上次推送事件的时间，用于控制日志推送频率
     * */
    private final Map<String, Long> lastNotifyTimeMap = new ConcurrentHashMap<>();

    public CodeBuildService(IGitProcessor gitProcessor,
                            @Qualifier("buildIoPool") Executor buildIoPool,
                            @Qualifier("buildPool") Executor buildPool,
                            @Qualifier("dockerBuildPool") Executor dockerBuildPool,
                            GlobalEnvConfig globalEnvConfig, CodeBuildFactory codeBuildFactory,
                            BuildProcessRegistry buildProcessRegistry,
                            DockerClientHolder dockerClientHolder) {
        this.gitProcessor = gitProcessor;
        this.buildIoPool = buildIoPool;
        this.buildPool = buildPool;
        this.dockerBuildPool = dockerBuildPool;
        this.globalEnvConfig = globalEnvConfig;
        this.codeBuildFactory = codeBuildFactory;
        this.buildProcessRegistry = buildProcessRegistry;
        this.dockerClientHolder = dockerClientHolder;
    }

    public void buildCode(CodeBuildParamDto codeBuildParam, TaskNode taskNode) {
        String recordId = codeBuildParam.getRecordId();
        saveStatus(recordId, ProcessStatus.RUNNING, "构建中", null);
        BuildProcessRegistry.BuildProcess processToken =
                buildProcessRegistry.register(recordId, taskNode.getHistoryId());

        String gitUrl = codeBuildParam.getGitUrl();
        String serviceName = Optional.ofNullable(codeBuildParam.getServiceName())
                .filter(StringUtils::isNoneBlank).orElseGet(() -> GitUtils.getServiceFromUrl(gitUrl));
        long timeoutMillis = resolveBuildTimeout(taskNode);

        try {
            CompletableFuture.supplyAsync(() -> callUnchecked(
                            () -> prepareWorkspace(codeBuildParam, taskNode, serviceName, processToken)),
                    buildIoPool)
                    .thenApplyAsync(workspace -> compileCode(codeBuildParam, taskNode, workspace,
                            timeoutMillis, processToken), buildPool)
                    .thenApplyAsync(outcome -> buildDockerImage(outcome, codeBuildParam, taskNode,
                            serviceName, processToken), dockerBuildPool)
                    .whenComplete((outcome, throwable) -> finishBuild(codeBuildParam, taskNode, processToken,
                            outcome, throwable));
        } catch (RuntimeException e) {
            // 池满被拒时异步任务根本没开始，必须在这里收口状态并释放取消令牌
            log.error("submit build task error recordId={}", recordId, e);
            buildProcessRegistry.unregister(recordId, processToken);
            saveStatus(recordId, ProcessStatus.FAIL,
                    StringUtils.defaultIfBlank(e.getMessage(), e.toString()), null);
        }
    }

    private BuildWorkspace prepareWorkspace(CodeBuildParamDto codeBuildParam, TaskNode taskNode,
                                            String serviceName,
                                            BuildProcessRegistry.BuildProcess processToken) throws Exception {
        checkCancelled(processToken);
        String workspace = globalEnvConfig.getBuildWorkspace(serviceName, codeBuildParam.getRecordId());
        updateProcessMsg(taskNode, "拉取代码: " + codeBuildParam.getGitUrl());
        updateProcessMsg(taskNode, "拉取分支: " + codeBuildParam.getBranches());
        pullCodeFrmGit(codeBuildParam, workspace);
        updateProcessMsg(taskNode, "拉取代码完成");
        String pomPath = getTargetPomPath(workspace, codeBuildParam.getPomPath());
        return new BuildWorkspace(workspace, new File(pomPath), serviceName);
    }

    private BuildOutcome compileCode(CodeBuildParamDto codeBuildParam, TaskNode taskNode,
                                     BuildWorkspace workspace, long timeoutMillis,
                                     BuildProcessRegistry.BuildProcess processToken) {
        checkCancelled(processToken);
        ICodeBuilder codeBuilder = codeBuildFactory.getCodeBuilder(codeBuildParam.getCode());
        CodeBuildContext context = new CodeBuildContext();
        context.setBuildFile(workspace.getPomFile().getPath());
        context.setTargetDir(workspace.getWorkspace());
        context.setServiceName(workspace.getServiceName());
        context.setVersion(codeBuildParam.getVersion());
        context.setBuildPath(codeBuildParam.getBuildVersion());
        context.setTimeoutMillis(timeoutMillis);
        context.setCancellation(processToken);
        Integer exitCode = codeBuilder.build(context, message -> {
            if (StringUtils.isNotBlank(message)) {
                notifyMessage(taskNode, message);
            }
        });
        log.info("get maven exit code={} recordId={}", exitCode, codeBuildParam.getRecordId());
        updateProcessMsg(taskNode, "代码产物构建完成 状态码: " + exitCode);
        if (!Objects.equals(BUILD_SUCCESS, exitCode)) {
            if (processToken.isCancelled()) {
                throw new BuildCancelledException();
            }
            String error = StringUtils.defaultIfBlank(context.getLastError(),
                    "构建失败，退出码: " + exitCode);
            if (context.isTimedOut()) {
                throw new BuildTimeoutException(error);
            }
            throw new BuildFailedException(error);
        }
        return new BuildOutcome(workspace, exitCode, null, context);
    }

    private BuildOutcome buildDockerImage(BuildOutcome outcome, CodeBuildParamDto codeBuildParam,
                                          TaskNode taskNode, String serviceName,
                                          BuildProcessRegistry.BuildProcess processToken) {
        checkCancelled(processToken);
        if (!checkImageRepository(codeBuildParam)) {
            return outcome;
        }
        updateProcessMsg(taskNode, "开始构建docker镜像");
        File pomFile = outcome.getWorkspace().getPomFile();
        String dockerFilePath = pomFile.getParentFile().getPath() + File.separator + "docker"
                + File.separator + "Dockerfile";
        String remoteImage = callUnchecked(
                () -> startBuildDocker(serviceName, dockerFilePath, codeBuildParam));
        updateProcessMsg(taskNode, "构建docker镜像完成 镜像地址: " + remoteImage);
        return new BuildOutcome(outcome.getWorkspace(), outcome.getExitCode(), remoteImage,
                outcome.getCodeBuildContext());
    }

    private void finishBuild(CodeBuildParamDto codeBuildParam, TaskNode taskNode,
                             BuildProcessRegistry.BuildProcess processToken,
                             BuildOutcome outcome, Throwable throwable) {
        String recordId = codeBuildParam.getRecordId();
        try {
            lastNotifyTimeMap.remove(recordId);
            if (Objects.nonNull(throwable)) {
                Throwable cause = unwrap(throwable);
                if (cause instanceof BuildCancelledException || processToken.isCancelled()) {
                    log.info("build cancelled recordId={}", recordId);
                    saveStatus(recordId, ProcessStatus.STOP, "构建已取消", null);
                    return;
                }
                log.error("buildCode error recordId={}", recordId, cause);
                String errorMsg = StringUtils.defaultIfBlank(cause.getMessage(), cause.toString());
                updateProcessMsg(taskNode, "构建失败: " + errorMsg);
                ProcessStatus status = cause instanceof BuildTimeoutException
                        ? ProcessStatus.TIMEOUT : ProcessStatus.FAIL;
                saveStatus(recordId, status, errorMsg, null);
                return;
            }
            File pomFile = outcome.getWorkspace().getPomFile();
            String deployDirPath = pomFile.getParentFile().getPath() + File.separator
                    + WindyConstants.DEPLOY;
            Map<String, Object> context = new HashMap<>();
            context.put(WindyConstants.IMAGE_NAME, StringUtils.defaultString(outcome.getRemoteImage()));
            context.put(WindyConstants.BUILD_FILE_PATH, deployDirPath);
            //构建节点只产出构建产物信息，归档上传由后续制品上传节点负责
            context.put(WindyConstants.BUILD_POM_PATH, pomFile.getPath());
            CodeBuildContext buildContext = outcome.getCodeBuildContext();
            if (Objects.nonNull(buildContext)) {
                context.put(WindyConstants.BUILD_REVISION,
                        StringUtils.defaultString(buildContext.getVersion()));
                context.put(WindyConstants.BUILD_TOOL_PATH,
                        StringUtils.defaultString(buildContext.getBuildPath()));
                context.put(WindyConstants.SERVICE_NAME,
                        StringUtils.defaultString(buildContext.getServiceName()));
            }
            saveStatus(recordId, ProcessStatus.SUCCESS, BUILD_SUCCESS_TIPS, context);
        } catch (Exception e) {
            log.error("finish build error recordId={}", recordId, e);
            saveStatus(recordId, ProcessStatus.FAIL,
                    StringUtils.defaultIfBlank(e.getMessage(), e.toString()), null);
        } finally {
            buildProcessRegistry.unregister(recordId, processToken);
        }
    }

    private long resolveBuildTimeout(TaskNode taskNode) {
        long timeout = Optional.ofNullable(taskNode.getExpireTime()).filter(expire -> expire > 0)
                .orElseGet(globalEnvConfig::getLoopQueryTimeout);
        long executeTime = Optional.ofNullable(taskNode.getExecuteTime())
                .orElse(System.currentTimeMillis());
        long elapsed = Math.max(0L, System.currentTimeMillis() - executeTime);
        return Math.max(1000L, timeout - elapsed);
    }

    private void checkCancelled(BuildProcessRegistry.BuildProcess processToken) {
        if (Objects.nonNull(processToken) && processToken.isCancelled()) {
            throw new BuildCancelledException();
        }
    }

    private static Throwable unwrap(Throwable throwable) {
        Throwable current = throwable;
        while (current instanceof CompletionException && Objects.nonNull(current.getCause())) {
            current = current.getCause();
        }
        return current;
    }

    private static <T> T callUnchecked(CheckedSupplier<T> supplier) {
        try {
            return supplier.get();
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new CompletionException(e);
        }
    }

    private boolean checkImageRepository(CodeBuildParamDto codeBuildParam) {
        if (Objects.equals(codeBuildParam.getDeployType(), DeployType.SSH.getType())) {
            return false;
        }
        return StringUtils.isNotBlank(codeBuildParam.getRepository()) && StringUtils.isNotBlank(
                codeBuildParam.getUser()) && StringUtils.isNotBlank(codeBuildParam.getPassword());
    }

    /**
     * 只有构建消息才需要运行日志
     */
    private void notifyMessage(TaskNode taskNode, String line) {
        if (StringUtils.isBlank(line)) {
            return;
        }
        String recordId = taskNode.getRecordId();
        QueryResponseModel model = statusMap.get(recordId);
        if (Objects.isNull(model)) {
            log.warn("build status is not found, recordId={}", recordId);
            return;
        }

        if (!line.contains("Progress") && !line.contains("Downloading") && !line.contains("Downloaded")) {
            model.addMessage(line);
            trimMessage(model.getMessage());
        }

        long now = System.currentTimeMillis();
        Long lastNotifyTime = lastNotifyTimeMap.get(recordId);
        if (Objects.nonNull(lastNotifyTime) && now - lastNotifyTime < NOTIFY_INTERVAL_MILLIS) {
            return;
        }
        lastNotifyTimeMap.put(recordId, now);

        PipelineStatusEvent statusEvent = PipelineStatusEvent.builder()
                .taskNode(taskNode)
                .processStatus(ProcessStatus.exchange(model.getStatus()))
                .errorMsg(tailSnapshot(model.getMessage(), NOTIFY_TAIL_LINES))
                .context(model.getContext())
                .build();
        PipelineEventFactory.sendNotifyEvent(statusEvent);
    }

    private void trimMessage(List<String> messages) {
        synchronized (messages) {
            while (messages.size() > MAX_MESSAGE_LINES) {
                messages.remove(0);
            }
        }
    }

    private static List<String> tailSnapshot(List<String> messages, int maxLines) {
        synchronized (messages) {
            int size = messages.size();
            int from = Math.max(0, size - maxLines);
            return new ArrayList<>(messages.subList(from, size));
        }
    }

    private String startBuildDocker(String serviceName, String dockerFilePath, CodeBuildParamDto param)
            throws InterruptedException {
        String version =
                Optional.ofNullable(param.getVersion()).filter(StringUtils::isNoneBlank).orElseGet(() -> VERSION_FORMATTER.format(
                        LocalDateTime.now()));
        File dockerFile = new File(dockerFilePath);
        if (!dockerFile.exists()) {
            throw new ExecuteException("未找到Dockerfile: " + dockerFilePath);
        }
        return buildDocker(serviceName.toLowerCase(), version, dockerFile, param);
    }

    private void pullCodeFrmGit(CodeBuildParamDto codeBuildParamDto, String workspace)
            throws Exception {
        if (codeBuildParamDto.isPublish()) {
            gitProcessor.createTempBranch(codeBuildParamDto, codeBuildParamDto.getBranches(),
                    workspace);
        } else {
            String branch = codeBuildParamDto.getBranches().stream().findFirst().orElse(null);
            try (Git git = gitProcessor.pullCodeFromGit(codeBuildParamDto, branch, workspace)) {
                log.info("pull code success recordId={} branch={}", codeBuildParamDto.getRecordId(),
                        branch);
            }
        }
    }

    private void updateProcessMsg(TaskNode taskNode, String message) {
        notifyMessage(taskNode, "======= " + message);
    }

    private void saveStatus(String recordId, ProcessStatus status, String message, Map<String, Object> context) {
        QueryResponseModel model = Optional.ofNullable(statusMap.get(recordId)).orElse(new QueryResponseModel());
        model.setStatus(status.getType());
        model.setContext(context);
        if (StringUtils.isNotBlank(message)) {
            model.addMessage(message);
        }
        model.setData(Collections.singletonMap("status", status.getType()));
        statusMap.put(recordId, model);
        statusUpdateTimes.put(recordId, System.currentTimeMillis());
        if (ProcessStatus.isCompleteStatus(status.getType())) {
            evictExpiredStatus();
        }
    }

    /**
     * 只在本条构建进入终态时擦除过期条目，构建过程中不产生额外遍历
     * */
    private void evictExpiredStatus() {
        long expireBefore = System.currentTimeMillis() - STATUS_RETAIN_MILLIS;
        statusUpdateTimes.entrySet().removeIf(entry -> {
            if (entry.getValue() > expireBefore) {
                return false;
            }
            statusMap.remove(entry.getKey());
            lastNotifyTimeMap.remove(entry.getKey());
            return true;
        });
    }

    private String getTargetPomPath(String pipelineWorkspace, String configPath) {
        return pipelineWorkspace + File.separator + configPath;
    }

    public QueryResponseModel getRecordStatus(String recordId) {
        return statusMap.get(recordId);
    }

    public String buildDocker(String imageName, String version, File dockerfile,
                              CodeBuildParamDto param) throws InterruptedException {
        DockerClient dockerClient = dockerClientHolder.getClient();
        String repository = param.getRepository();
        String imageUrl = repository.endsWith(SUFFIX) ? repository : repository + SUFFIX;
        String tag = imageName + SPLIT_STRING + version;
        String imageRepository = imageUrl + tag;
        log.info("docker imageRepository={} recordId={}", imageRepository, param.getRecordId());

        // 设置登陆远程仓库的用户信息
        AuthConfig authConfig = new AuthConfig().withRegistryAddress(repository)
                .withUsername(param.getUser()).withPassword(param.getPassword());
        AuthConfigurations authConfigs = new AuthConfigurations();
        authConfigs.addConfig(authConfig);
        try {
            //构建镜像
            BuildImageResultCallback callback = new BuildImageResultCallback() {
                @Override
                public void onStart(java.io.Closeable stream) {
                    super.onStart(stream);
                    log.info("start build docker image recordId={}", param.getRecordId());
                }
            };
            dockerClient.buildImageCmd().withDockerfile(dockerfile)
                    .withBuildAuthConfigs(authConfigs)
                    .withTags(Collections.singleton(imageRepository)).exec(callback).awaitImageId();

            // 将镜像推送到远程镜像仓库
            Adapter<PushResponseItem> responseItemAdapter = dockerClient.pushImageCmd(imageRepository)
                    .withAuthConfig(authConfig).start();
            responseItemAdapter.awaitCompletion();
        } catch (DockerException e) {
            throw new ExecuteException("构建或推送镜像失败: " + e.getMessage());
        }
        return imageRepository;
    }

    @FunctionalInterface
    private interface CheckedSupplier<T> {
        T get() throws Exception;
    }

    private static class BuildWorkspace {
        private final String workspace;
        private final File pomFile;
        private final String serviceName;

        BuildWorkspace(String workspace, File pomFile, String serviceName) {
            this.workspace = workspace;
            this.pomFile = pomFile;
            this.serviceName = serviceName;
        }

        String getWorkspace() {
            return workspace;
        }

        File getPomFile() {
            return pomFile;
        }

        String getServiceName() {
            return serviceName;
        }
    }

    private static class BuildOutcome {
        private final BuildWorkspace workspace;
        private final Integer exitCode;
        private final String remoteImage;
        private final CodeBuildContext codeBuildContext;

        BuildOutcome(BuildWorkspace workspace, Integer exitCode, String remoteImage,
                CodeBuildContext codeBuildContext) {
            this.workspace = workspace;
            this.exitCode = exitCode;
            this.remoteImage = remoteImage;
            this.codeBuildContext = codeBuildContext;
        }

        BuildWorkspace getWorkspace() {
            return workspace;
        }

        Integer getExitCode() {
            return exitCode;
        }

        String getRemoteImage() {
            return remoteImage;
        }

        CodeBuildContext getCodeBuildContext() {
            return codeBuildContext;
        }
    }

    private static class BuildCancelledException extends RuntimeException {
        BuildCancelledException() {
            super("构建已取消");
        }
    }

    private static class BuildTimeoutException extends RuntimeException {
        BuildTimeoutException(String message) {
            super(message);
        }
    }

    private static class BuildFailedException extends RuntimeException {
        BuildFailedException(String message) {
            super(message);
        }
    }
}
