package com.zj.client.handler.pipeline.build.maven;

import com.google.common.base.Preconditions;
import com.zj.client.config.GlobalEnvConfig;
import com.zj.client.handler.pipeline.build.CodeBuildContext;
import com.zj.client.handler.pipeline.build.IBuildNotifyListener;
import com.zj.client.handler.pipeline.build.ICodeBuilder;
import com.zj.client.service.BuildSlotPool;
import com.zj.client.utils.ProcessExecutor;
import com.zj.common.entity.WindyConstants;
import com.zj.contract.support.enums.ToolType;
import com.zj.contract.support.exception.ExecuteException;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.ResourceUtils;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 通过受控 maven 子进程构建 java 代码。
 *
 * <p>不再使用 maven-invoker：它内部同样是 fork 一个独立 maven JVM，但无法取消、没有超时，
 * 且每次都会把 ~/.m2 作为共享仓库。这里走 ProcessExecutor，支持超时/取消杀进程树，
 * 并按构建槽位使用独立的本地仓库分片</p>
 *
 * @author guyuelan
 * @since 2023/3/29
 */
@Slf4j
@Component
public class JavaMavenBuilder implements ICodeBuilder {
  public static final String SH_COMMAND_FORMAT = "nohup java -jar %s > app.log 2>&1 &";
  private static final int TAIL_LIMIT = 200;
  private static final int TAIL_SUMMARY_LINES = 30;

  private final GlobalEnvConfig globalEnvConfig;
  private final BuildSlotPool buildSlotPool;
  private List<String> templateShell = new ArrayList<>();

  public JavaMavenBuilder(GlobalEnvConfig globalEnvConfig, BuildSlotPool buildSlotPool) {
    this.globalEnvConfig = globalEnvConfig;
    this.buildSlotPool = buildSlotPool;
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
  public String codeType() {
    return ToolType.JAVA.getType();
  }

  @Override
  public Integer build(CodeBuildContext context, IBuildNotifyListener notifyListener) {
    Integer slot = null;
    try {
      log.info("start build java code serviceName={} version={}", context.getServiceName(),
          context.getVersion());
      slot = buildSlotPool.acquire();
      Integer exitCode = buildMaven(context, notifyListener, slot);
      if (!Objects.equals(0, exitCode)) {
        return exitCode;
      }
      copyJar2DeployDir(context);
      return exitCode;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      context.setLastError("构建被中断");
      log.warn("build java code interrupted serviceName={}", context.getServiceName());
      return -1;
    } catch (Exception e) {
      log.error("execute maven error serviceName={}", context.getServiceName(), e);
      context.setLastError(StringUtils.defaultIfBlank(e.getMessage(), e.toString()));
      return -1;
    } finally {
      buildSlotPool.release(slot);
    }
  }

  private Integer buildMaven(CodeBuildContext context, IBuildNotifyListener notifyListener, int slot)
      throws IOException {
    File pomFile = new File(context.getBuildFile());
    File baseDirectory = pomFile.getParentFile();
    if (Objects.isNull(baseDirectory) || !baseDirectory.exists()) {
      throw new ExecuteException("pom file not found: " + context.getBuildFile());
    }

    String mavenHome = Optional.ofNullable(context.getBuildPath()).filter(StringUtils::isNoneBlank)
        .orElseGet(globalEnvConfig::getMavenPath);
    Preconditions.checkNotNull(mavenHome, "maven path can not find , consider to fix it");

    String executable = resolveMavenExecutable(mavenHome);
    List<String> command = buildMavenCommand(executable, context, slot);
    notifyListener.notifyMessage("执行构建命令: " + String.join(" ", command));

    ProcessExecutor.Result result = ProcessExecutor.execute(command, baseDirectory, null,
        context.getTimeoutMillis(), notifyListener::notifyMessage, context.getCancellation(),
        TAIL_LIMIT);
    if (result.isCancelled()) {
      context.setLastError("构建已取消");
      return -1;
    }
    if (result.isTimedOut()) {
      context.setLastError("构建超时");
      context.setTimedOut(true);
      return -1;
    }
    if (!result.isSuccess()) {
      String tail = result.tailSummary(TAIL_SUMMARY_LINES);
      String error = StringUtils.isNotBlank(tail)
          ? "maven build failed, exitCode=" + result.getExitCode() + "\n" + tail
          : "maven build failed, exitCode=" + result.getExitCode();
      context.setLastError(error);
    }
    log.info("maven build exitCode={} serviceName={}", result.getExitCode(), context.getServiceName());
    return result.getExitCode();
  }

  private String resolveMavenExecutable(String mavenHome) {
    String configured = globalEnvConfig.getBuildMavenExecutable();
    if (StringUtils.isNotBlank(configured)) {
      File configuredFile = new File(configured);
      if (configuredFile.isAbsolute() && configuredFile.exists()) {
        return configuredFile.getAbsolutePath();
      }
      File underMavenHome = new File(mavenHome, configured);
      if (underMavenHome.exists()) {
        return underMavenHome.getAbsolutePath();
      }
      // 允许直接配置 PATH 中的命令，如 mvnd
      return configured;
    }
    File homeDir = new File(mavenHome);
    if (homeDir.isFile()) {
      return homeDir.getAbsolutePath();
    }
    return new File(new File(homeDir, "bin"), "mvn").getAbsolutePath();
  }

  private List<String> buildMavenCommand(String executable, CodeBuildContext context, int slot) {
    List<String> command = new ArrayList<>();
    command.add(executable);
    command.add("-B");
    command.add("-ntp");
    String parallelThreads = globalEnvConfig.getBuildParallelThreads();
    if (StringUtils.isNotBlank(parallelThreads)) {
      command.add("-T");
      command.add(parallelThreads.trim());
    }
    if (globalEnvConfig.isBuildSkipTests()) {
      command.add("-DskipTests");
    }
    command.add("-Dmaven.repo.local=" + globalEnvConfig.getMavenRepositorySlot(slot));
    if (StringUtils.isNotBlank(context.getVersion())) {
      command.add("-Drevision=" + context.getVersion());
    }
    command.add("package");
    return command;
  }

  /**
   * 将jar文件拷贝到部署目录
   */
  private void copyJar2DeployDir(CodeBuildContext context) throws IOException {
    File pomFile = new File(context.getBuildFile());
    File jarFile = MavenArtifactLocator.locate(pomFile, context.getVersion());

    //ssh镜像部署
    String destDir = pomFile.getParentFile().getPath() + File.separator + WindyConstants.DEPLOY;
    File dir = new File(destDir);
    createSHFileIfNeed(jarFile.getName(), destDir, dir);
    FileUtils.copyToDirectory(jarFile, dir);

    //docker镜像部署
    String dockerDir = pomFile.getParentFile().getPath() + File.separator + WindyConstants.DOCKER;
    File dockerDirFile = new File(dockerDir);
    createSHFileIfNeed(jarFile.getName(), dockerDir, dockerDirFile);
    FileUtils.copyToDirectory(jarFile, dockerDirFile);
  }

  private void createSHFileIfNeed(String jarName, String destDir, File dir) throws IOException {
    if (!dir.exists()) {
      boolean result = dir.mkdirs();
      log.debug("creat sh file parent path result={}", result);
    }

    Collection<File> shFiles = FileUtils.listFiles(dir, new String[]{"sh"}, false);
    if (CollectionUtils.isNotEmpty(shFiles)) {
      log.info("destination dir={} hava sh file, not create default sh file", destDir);
      return;
    }
    createDefaultSHFile(destDir, jarName);
  }

  private void createDefaultSHFile(String destDir, String name) {
    try {
      File destFile = new File(destDir + File.separator + "start.sh");
      List<String> commands = new ArrayList<>(
          Optional.ofNullable(templateShell).orElse(Collections.emptyList()));
      String command = String.format(SH_COMMAND_FORMAT, name);
      commands.add(command);
      FileUtils.writeLines(destFile, StandardCharsets.UTF_8.name(), commands, "\r\n", true);
    } catch (IOException e) {
      log.error("write event to file error", e);
    }
  }
}
