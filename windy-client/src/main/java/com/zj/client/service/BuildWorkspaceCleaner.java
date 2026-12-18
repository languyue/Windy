package com.zj.client.service;

import com.zj.client.config.GlobalEnvConfig;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.FileUtils;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.IOException;
import java.util.Objects;

/**
 * 定期清理过期的构建/合并工作区。
 *
 * <p>构建工作区按 recordId 隔离后每次构建都会新生成一个完整检出目录，
 * 部署节点又依赖构建产物目录，所以不能构建完立即删，只能按保留天数定期清理</p>
 */
@Slf4j
@Component
public class BuildWorkspaceCleaner {

  private static final long MILLIS_PER_DAY = 24 * 60 * 60 * 1000L;

  private final GlobalEnvConfig globalEnvConfig;

  public BuildWorkspaceCleaner(GlobalEnvConfig globalEnvConfig) {
    this.globalEnvConfig = globalEnvConfig;
  }

  @Scheduled(cron = "0 30 3 * * ?")
  public void cleanExpiredWorkspaces() {
    int retainDays = globalEnvConfig.getBuildWorkspaceRetainDays();
    if (retainDays <= 0) {
      return;
    }
    long expireBefore = System.currentTimeMillis() - retainDays * MILLIS_PER_DAY;
    int cleaned = cleanRoot(new File(globalEnvConfig.getBuildRoot()), expireBefore)
        + cleanRoot(new File(globalEnvConfig.getMergeRoot()), expireBefore);
    if (cleaned > 0) {
      log.info("clean expired workspaces count={} retainDays={}", cleaned, retainDays);
    }
  }

  private int cleanRoot(File root, long expireBefore) {
    if (!root.isDirectory()) {
      return 0;
    }
    File[] serviceDirs = root.listFiles(File::isDirectory);
    if (Objects.isNull(serviceDirs)) {
      return 0;
    }
    int cleaned = 0;
    for (File serviceDir : serviceDirs) {
      File[] recordDirs = serviceDir.listFiles(File::isDirectory);
      if (Objects.isNull(recordDirs)) {
        continue;
      }
      for (File recordDir : recordDirs) {
        if (recordDir.lastModified() > expireBefore) {
          continue;
        }
        try {
          FileUtils.deleteDirectory(recordDir);
          cleaned++;
        } catch (IOException e) {
          log.warn("delete expired workspace error path={}", recordDir.getAbsolutePath(), e);
        }
      }
      deleteIfEmpty(serviceDir);
    }
    return cleaned;
  }

  private void deleteIfEmpty(File dir) {
    String[] files = dir.list();
    if (Objects.nonNull(files) && files.length == 0) {
      boolean deleted = dir.delete();
      log.debug("delete empty workspace dir={} result={}", dir.getAbsolutePath(), deleted);
    }
  }
}
