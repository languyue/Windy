package com.zj.client.handler.pipeline.build.maven;

import com.google.common.base.Preconditions;
import com.zj.client.config.GlobalEnvConfig;
import org.apache.commons.lang3.StringUtils;

import java.io.File;
import java.util.Optional;

/**
 * 解析 maven 可执行命令：优先使用节点/全局配置的构建工具目录，
 * 兼容 build.maven-executable 配置的绝对路径、相对 mavenHome 路径或 PATH 中的命令。
 */
public final class MavenExecutableResolver {

  private MavenExecutableResolver() {
  }

  public static String resolve(GlobalEnvConfig globalEnvConfig, String buildPath) {
    String mavenHome = Optional.ofNullable(buildPath).filter(StringUtils::isNoneBlank)
        .orElseGet(globalEnvConfig::getMavenPath);
    Preconditions.checkNotNull(mavenHome, "maven path can not find , consider to fix it");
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
}
