package com.zj.client.config;

import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.IOException;

@Slf4j
@Component
public class GlobalEnvConfig {

  public static final String WINDY = "windy";
  public static final String BUILD = "build";
  public static final String MERGE = "merge";
  public static final String GIT_CACHE = "git-cache";
  public static final String MAVEN_REPO = "maven-repo";
  public static final String WINDY_DEPLOY = "windy-deploy";
  public static final String GENERATE = "generate";

  private static final String SHARD_PREFIX = "shard-";

  @Setter
  @Value("${windy.pipeline.workspace:/opt/windy}")
  private String workspace;

  @Getter
  @Value("${windy.loop.query.timeout:7200000}")
  private Long loopQueryTimeout;

  @Setter
  @Getter
  @Value("${windy.pipeline.maven.path}")
  private String mavenPath;

  /**
   * maven 本地仓库根目录，留空时使用工作区下的 maven-repo
   */
  @Value("${windy.pipeline.maven.repository:}")
  private String mavenRepository = "";

  /**
   * 同时执行的构建数，<=0 时按机器核数自动计算
   */
  @Value("${windy.pipeline.build.max-concurrency:0}")
  private int buildMaxConcurrency = 0;

  /**
   * 构建/合并工作区保留天数，<=0 时不自动清理
   */
  @Value("${windy.pipeline.build.workspace-retain-days:7}")
  private int buildWorkspaceRetainDays = 7;

  @Value("${windy.pipeline.build.skip-tests:true}")
  private boolean buildSkipTests = true;

  /**
   * maven -T 并行构建线程数，留空不启用
   */
  @Value("${windy.pipeline.build.parallel-threads:}")
  private String buildParallelThreads = "";

  /**
   * 构建命令路径，留空时使用 maven.path/bin/mvn，可配置为 mvnd
   */
  @Value("${windy.pipeline.build.maven-executable:}")
  private String buildMavenExecutable = "";

  /**
   * 二方包生成部署超时时间（毫秒），超时后杀掉 maven 进程并上报 TIMEOUT
   */
  @Value("${windy.generate.deploy-timeout-millis:1800000}")
  private long generateDeployTimeoutMillis = 1800000L;

  public String getWorkspace() {
    if (!isWorkspaceExist(workspace)) {
      try {
        return new File("").getCanonicalPath() + File.separator + WINDY;
      } catch (IOException e) {
        log.warn("get work space error", e);
      }
    }
    return workspace;
  }

  public String getBuildRoot() {
    return getWorkspace() + File.separator + BUILD;
  }

  public String getMergeRoot() {
    return getWorkspace() + File.separator + MERGE;
  }

  public String getGitCacheRoot() {
    return getWorkspace() + File.separator + GIT_CACHE;
  }

  /**
   * 构建工作区按 recordId 隔离，每次构建独立目录，避免同服务多流水线并发时互相覆盖
   */
  public String getBuildWorkspace(String service, String recordId) {
    return getBuildRoot() + File.separator + safeSegment(service) + File.separator + safeSegment(recordId);
  }

  /**
   * 二方包生成工作区按服务与生成记录隔离，避免同服务并发生成不同版本互相覆盖
   */
  public String getGenerateWorkspace(String service, String recordId) {
    return getWorkspace() + File.separator + GENERATE + File.separator + safeSegment(service)
        + File.separator + safeSegment(recordId);
  }

  public String getMergeWorkspace(String service, String recordId) {
    return getMergeRoot() + File.separator + safeSegment(service) + File.separator + safeSegment(recordId);
  }

  /**
   * 制品部署工作目录按执行历史与制品隔离，避免并发部署或重试互相覆盖
   */
  public String getArtifactDeployWorkspace(String historyId, String artifactId) {
    return getWorkspace() + File.separator + WINDY_DEPLOY + File.separator + safeSegment(historyId)
        + File.separator + safeSegment(artifactId);
  }

  public String getMavenRepositoryRoot() {
    if (StringUtils.isNotBlank(mavenRepository)) {
      return mavenRepository;
    }
    return getWorkspace() + File.separator + MAVEN_REPO;
  }

  /**
   * 每个构建槽位独占一个本地仓库分片，避免多个 maven 进程并发写同一个 ~/.m2
   */
  public String getMavenRepositorySlot(int slot) {
    return getMavenRepositoryRoot() + File.separator + SHARD_PREFIX + Math.max(0, slot);
  }

  public int getBuildMaxConcurrency() {
    if (buildMaxConcurrency > 0) {
      return buildMaxConcurrency;
    }
    int cores = Runtime.getRuntime().availableProcessors();
    return Math.min(8, Math.max(2, cores / 2));
  }

  public int getBuildWorkspaceRetainDays() {
    return buildWorkspaceRetainDays;
  }

  public boolean isBuildSkipTests() {
    return buildSkipTests;
  }

  public String getBuildParallelThreads() {
    return buildParallelThreads;
  }

  public String getBuildMavenExecutable() {
    return buildMavenExecutable;
  }

  public long getGenerateDeployTimeoutMillis() {
    return generateDeployTimeoutMillis;
  }

  private boolean isWorkspaceExist(String workspace) {
    return new File(workspace).exists();
  }

  private static String safeSegment(String segment) {
    if (StringUtils.isBlank(segment)) {
      return "unknown";
    }
    String safe = segment.replaceAll("[\\\\/:*?\"<>|\\s]", "_");
    if ("..".equals(safe) || ".".equals(safe)) {
      return "_";
    }
    return safe;
  }
}
