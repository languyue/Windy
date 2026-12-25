package com.zj.client.handler.pipeline.executer.trigger.strategy;

import com.zj.client.config.GlobalEnvConfig;
import com.zj.client.handler.pipeline.build.IBuildNotifyListener;
import com.zj.client.handler.pipeline.build.maven.MavenArtifactArchiver;
import com.zj.client.handler.pipeline.build.maven.MavenArtifactLocator;
import com.zj.client.handler.pipeline.build.maven.MavenExecutableResolver;
import com.zj.client.handler.pipeline.executer.trigger.INodeTrigger;
import com.zj.client.handler.pipeline.executer.vo.QueryResponseModel;
import com.zj.client.service.BuildProcessRegistry;
import com.zj.client.service.BuildSlotPool;
import com.zj.common.enums.ExecuteType;
import com.zj.contract.model.pipeline.node.ArtifactUploadContext;
import com.zj.contract.model.pipeline.node.RefreshContext;
import com.zj.contract.model.pipeline.node.TaskNode;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.support.exception.ExecuteException;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.io.File;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

/**
 * 制品上传节点：由 master 调度到前置构建节点所在的 client，直接读取本地构建产物上传为制品。
 *
 * <p>上传结果（WindyConstants.ARTIFACT_* 键值）作为终态 QueryResponseModel.context
 * 回传 master，由 PipelineArtifactRecorder 落库并回写执行历史</p>
 *
 * @author guyuelan
 */
@Slf4j
@Component
public class ArtifactUploadTrigger implements INodeTrigger<ArtifactUploadContext> {

  private static final String JAR_SUFFIX = ".jar";

  /**
   * 上传状态只服务于单次节点的轮询，轮询读到终态后就不会再回来，
   * 超过保留期后在终态时惰性清理，避免进程长期运行持续堆积历史状态
   */
  private static final long STATUS_RETAIN_MILLIS = TimeUnit.HOURS.toMillis(2);

  private final MavenArtifactArchiver artifactArchiver;
  private final GlobalEnvConfig globalEnvConfig;
  private final BuildSlotPool buildSlotPool;
  private final BuildProcessRegistry buildProcessRegistry;
  private final Executor buildIoPool;
  private final Map<String, QueryResponseModel> statusMap = new ConcurrentHashMap<>();
  private final Map<String, Long> statusUpdateTimes = new ConcurrentHashMap<>();

  public ArtifactUploadTrigger(MavenArtifactArchiver artifactArchiver,
                               GlobalEnvConfig globalEnvConfig,
                               BuildSlotPool buildSlotPool,
                               BuildProcessRegistry buildProcessRegistry,
                               @Qualifier("buildIoPool") Executor buildIoPool) {
    this.artifactArchiver = artifactArchiver;
    this.globalEnvConfig = globalEnvConfig;
    this.buildSlotPool = buildSlotPool;
    this.buildProcessRegistry = buildProcessRegistry;
    this.buildIoPool = buildIoPool;
  }

  @Override
  public ExecuteType type() {
    return ExecuteType.ARTIFACT;
  }

  @Override
  public void triggerRun(ArtifactUploadContext context, TaskNode taskNode) {
    if (Objects.isNull(context) || StringUtils.isBlank(context.getBuildFilePath())
        || StringUtils.isBlank(context.getPomPath())) {
      throw new ExecuteException(
          "未找到前置构建节点产物信息，请确认制品上传节点位于构建节点之后且构建节点已成功");
    }
    File jarFile = locateArtifact(context);
    String recordId = taskNode.getRecordId();
    saveStatus(recordId, ProcessStatus.RUNNING, "开始上传制品: " + jarFile.getName(), null);
    BuildProcessRegistry.BuildProcess processToken = buildProcessRegistry.register(recordId,
        taskNode.getHistoryId());
    try {
      CompletableFuture.supplyAsync(
              () -> uploadArtifact(context, jarFile, taskNode, processToken, recordId),
              buildIoPool)
          .whenComplete((result, throwable) -> finishUpload(recordId, processToken, result,
              throwable));
    } catch (RuntimeException e) {
      // 池满被拒时异步任务根本没开始，必须在这里收口状态并释放取消令牌
      log.error("submit artifact upload task error recordId={}", recordId, e);
      buildProcessRegistry.unregister(recordId, processToken);
      saveStatus(recordId, ProcessStatus.FAIL,
          StringUtils.defaultIfBlank(e.getMessage(), e.toString()), null);
    }
  }

  @Override
  public QueryResponseModel queryStatus(RefreshContext refreshContext, TaskNode taskNode) {
    return statusMap.get(taskNode.getRecordId());
  }

  private File locateArtifact(ArtifactUploadContext context) {
    File deployDir = new File(context.getBuildFilePath());
    File jarInDeploy = locateInDeployDir(deployDir);
    if (Objects.nonNull(jarInDeploy)) {
      return jarInDeploy;
    }
    try {
      return MavenArtifactLocator.locate(new File(context.getPomPath()), context.getVersion());
    } catch (RuntimeException e) {
      throw new ExecuteException("未找到构建产物jar: "
          + StringUtils.defaultIfBlank(e.getMessage(), e.toString()));
    }
  }

  /**
   * 构建节点已把jar拷贝到deploy目录，直接从中取最新的可部署jar
   */
  private File locateInDeployDir(File deployDir) {
    if (!deployDir.isDirectory()) {
      return null;
    }
    Collection<File> jars = FileUtils.listFiles(deployDir, new String[]{"jar"}, false);
    return jars.stream().filter(this::isDeployableJar)
        .max(Comparator.comparingLong(File::lastModified)
            .thenComparing(File::getAbsolutePath))
        .orElse(null);
  }

  private boolean isDeployableJar(File file) {
    String name = file.getName();
    if (!name.endsWith(JAR_SUFFIX) || name.startsWith("original-")) {
      return false;
    }
    return !name.endsWith("-sources.jar") && !name.endsWith("-javadoc.jar")
        && !name.endsWith("-tests.jar") && !name.endsWith("-test.jar");
  }

  private Map<String, Object> uploadArtifact(ArtifactUploadContext context, File jarFile,
      TaskNode taskNode, BuildProcessRegistry.BuildProcess processToken, String recordId) {
    if (processToken.isCancelled()) {
      throw new ExecuteException("制品上传已取消");
    }
    IBuildNotifyListener notifyListener = message -> appendMessage(recordId, message);
    long timeoutMillis = resolveUploadTimeout(taskNode);
    if (StringUtils.isBlank(context.getMavenUrl())) {
      log.info("maven repository not configured, upload artifact to local store serviceName={}",
          context.getServiceName());
      return artifactArchiver.archiveToLocalStore(context, jarFile, notifyListener);
    }
    String mavenExecutable = MavenExecutableResolver.resolve(globalEnvConfig,
        context.getMavenPath());
    Integer slot = null;
    try {
      slot = buildSlotPool.acquire();
      return artifactArchiver.archive(context, jarFile, mavenExecutable,
          globalEnvConfig.getMavenRepositorySlot(slot), timeoutMillis, notifyListener,
          processToken);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new ExecuteException("制品上传被中断");
    } finally {
      buildSlotPool.release(slot);
    }
  }

  private void finishUpload(String recordId, BuildProcessRegistry.BuildProcess processToken,
      Map<String, Object> result, Throwable throwable) {
    try {
      if (Objects.nonNull(throwable)) {
        Throwable cause = unwrap(throwable);
        if (processToken.isCancelled()) {
          log.info("artifact upload cancelled recordId={}", recordId);
          saveStatus(recordId, ProcessStatus.STOP, "制品上传已取消", null);
          return;
        }
        log.error("artifact upload error recordId={}", recordId, cause);
        String errorMsg = StringUtils.defaultIfBlank(cause.getMessage(), cause.toString());
        saveStatus(recordId, ProcessStatus.FAIL, errorMsg, null);
        return;
      }
      saveStatus(recordId, ProcessStatus.SUCCESS, "制品上传成功", result);
    } catch (Exception e) {
      log.error("finish artifact upload error recordId={}", recordId, e);
      saveStatus(recordId, ProcessStatus.FAIL,
          StringUtils.defaultIfBlank(e.getMessage(), e.toString()), null);
    } finally {
      buildProcessRegistry.unregister(recordId, processToken);
    }
  }

  private long resolveUploadTimeout(TaskNode taskNode) {
    long timeout = Optional.ofNullable(taskNode.getExpireTime()).filter(expire -> expire > 0)
        .orElseGet(globalEnvConfig::getLoopQueryTimeout);
    long executeTime = Optional.ofNullable(taskNode.getExecuteTime())
        .orElse(System.currentTimeMillis());
    long elapsed = Math.max(0L, System.currentTimeMillis() - executeTime);
    return Math.max(1000L, timeout - elapsed);
  }

  private static Throwable unwrap(Throwable throwable) {
    Throwable current = throwable;
    while (current instanceof CompletionException && Objects.nonNull(current.getCause())) {
      current = current.getCause();
    }
    return current;
  }

  private void appendMessage(String recordId, String message) {
    if (StringUtils.isBlank(message)) {
      return;
    }
    QueryResponseModel model = statusMap.get(recordId);
    if (Objects.nonNull(model)) {
      model.addMessage(message);
    }
  }

  private void saveStatus(String recordId, ProcessStatus status, String message,
      Map<String, Object> context) {
    QueryResponseModel model = Optional.ofNullable(statusMap.get(recordId))
        .orElse(new QueryResponseModel());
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

  private void evictExpiredStatus() {
    long expireBefore = System.currentTimeMillis() - STATUS_RETAIN_MILLIS;
    statusUpdateTimes.entrySet().removeIf(entry -> {
      if (entry.getValue() > expireBefore) {
        return false;
      }
      statusMap.remove(entry.getKey());
      return true;
    });
  }
}
