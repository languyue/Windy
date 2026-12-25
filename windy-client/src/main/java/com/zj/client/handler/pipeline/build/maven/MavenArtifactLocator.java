package com.zj.client.handler.pipeline.build.maven;

import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.maven.model.Build;
import org.apache.maven.model.Model;
import org.apache.maven.model.Parent;
import org.apache.maven.model.io.xpp3.MavenXpp3Reader;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Properties;
import java.util.stream.Collectors;

/**
 * 从模块 target 目录定位构建产物 jar。
 *
 * <p>原来用 FileUtils.listFiles 递归取第一个 jar，命中顺序取决于文件系统，
 * 多模块或存在 original-/sources/javadoc 包时会拿错包。这里解析 pom 得到
 * finalName/version，优先取 target 下精确命名的可运行 jar</p>
 */
@Slf4j
public final class MavenArtifactLocator {

  private static final String JAR_SUFFIX = ".jar";
  private static final String TARGET_DIR = "target";

  private MavenArtifactLocator() {
  }

  public static File locate(File pomFile, String versionOverride) {
    File sourceDir = pomFile.getParentFile();
    Model model = readModel(pomFile);
    String artifactId = Objects.nonNull(model) ? model.getArtifactId() : null;
    String version = resolveVersion(model, versionOverride);
    String finalName = resolveFinalName(model, artifactId, version);
    File targetDir = resolveTargetDir(model, sourceDir);

    List<File> candidates = collectJarCandidates(targetDir);
    if (candidates.isEmpty()) {
      //多模块聚合 pom 自身 target 下可能没有 jar，退回到整个模块目录下查找
      candidates = collectJarCandidates(sourceDir);
    }
    if (candidates.isEmpty()) {
      throw new ApiException(ErrorCode.NOT_FIND_JAR);
    }
    File selected = selectBestCandidate(candidates, finalName, targetDir);
    log.info("locate jar pom={} version={} finalName={} jar={}", pomFile.getAbsolutePath(),
        version, finalName, selected.getAbsolutePath());
    return selected;
  }

  private static Model readModel(File pomFile) {
    if (!pomFile.isFile()) {
      return null;
    }
    try (Reader reader = new InputStreamReader(new FileInputStream(pomFile), StandardCharsets.UTF_8)) {
      return new MavenXpp3Reader().read(reader);
    } catch (Exception e) {
      log.warn("parse pom error, fallback to file scan, pom={}", pomFile.getAbsolutePath(), e);
      return null;
    }
  }

  private static String resolveVersion(Model model, String versionOverride) {
    if (StringUtils.isNotBlank(versionOverride)) {
      return versionOverride;
    }
    if (Objects.isNull(model)) {
      return null;
    }
    String version = model.getVersion();
    if (StringUtils.isBlank(version)) {
      Parent parent = model.getParent();
      version = Objects.nonNull(parent) ? parent.getVersion() : null;
    }
    return resolvePlaceholders(version, model, versionOverride, null, model.getArtifactId());
  }

  private static String resolveFinalName(Model model, String artifactId, String version) {
    if (Objects.isNull(model)) {
      return null;
    }
    Build build = model.getBuild();
    if (Objects.nonNull(build) && StringUtils.isNotBlank(build.getFinalName())) {
      String finalName = resolvePlaceholders(build.getFinalName(), model, version, version, artifactId);
      if (StringUtils.isNotBlank(finalName) && !finalName.contains("${")) {
        return finalName;
      }
    }
    if (StringUtils.isBlank(artifactId)) {
      return null;
    }
    if (StringUtils.isBlank(version) || version.contains("${")) {
      return artifactId;
    }
    return artifactId + "-" + version;
  }

  private static File resolveTargetDir(Model model, File sourceDir) {
    if (Objects.nonNull(model) && Objects.nonNull(model.getBuild())
        && StringUtils.isNotBlank(model.getBuild().getDirectory())
        && !model.getBuild().getDirectory().contains("${")) {
      String directory = model.getBuild().getDirectory();
      File configured = new File(directory);
      return configured.isAbsolute() ? configured : new File(sourceDir, directory);
    }
    return new File(sourceDir, TARGET_DIR);
  }

  private static String resolvePlaceholders(String value, Model model, String versionOverride,
      String resolvedVersion, String artifactId) {
    if (StringUtils.isBlank(value)) {
      return value;
    }
    String result = value;
    Properties properties = Objects.nonNull(model) ? model.getProperties() : new Properties();
    String revision = firstNonBlank(versionOverride, properties.getProperty("revision"), resolvedVersion);
    result = result.replace("${revision}", StringUtils.defaultString(revision));
    String version = firstNonBlank(resolvedVersion,
        properties.getProperty("project.version"), model != null ? model.getVersion() : null);
    result = result.replace("${project.version}", StringUtils.defaultString(version));
    result = result.replace("${version}", StringUtils.defaultString(version));
    result = result.replace("${project.artifactId}", StringUtils.defaultString(artifactId));
    result = result.replace("${artifactId}", StringUtils.defaultString(artifactId));
    return result;
  }

  private static String firstNonBlank(String... values) {
    for (String value : values) {
      if (StringUtils.isNotBlank(value)) {
        return value;
      }
    }
    return null;
  }

  private static List<File> collectJarCandidates(File rootDir) {
    if (Objects.isNull(rootDir) || !rootDir.isDirectory()) {
      return new ArrayList<>();
    }
    Collection<File> files = FileUtils.listFiles(rootDir, new String[]{"jar"}, true);
    return files.stream().filter(MavenArtifactLocator::isDeployableJar)
        .collect(Collectors.toList());
  }

  private static boolean isDeployableJar(File file) {
    String name = file.getName();
    if (!name.endsWith(JAR_SUFFIX) || name.startsWith("original-")) {
      return false;
    }
    if (name.endsWith("-sources.jar") || name.endsWith("-javadoc.jar")
        || name.endsWith("-tests.jar") || name.endsWith("-test.jar")
        || name.endsWith("-test-sources.jar") || name.endsWith("-tests-sources.jar")) {
      return false;
    }
    String path = file.getAbsolutePath().replace('\\', '/');
    return !path.contains("/deploy/") && !path.contains("/docker/") && !path.contains("/.git/");
  }

  private static File selectBestCandidate(List<File> candidates, String finalName, File targetDir) {
    Comparator<File> comparator = Comparator
        .comparingInt((File file) -> isExactMatch(file, finalName) ? 0 : 1)
        .thenComparingInt(file -> Objects.equals(file.getParentFile(), targetDir) ? 0 : 1)
        .thenComparing(Comparator.comparingLong(File::lastModified).reversed())
        .thenComparing(File::getAbsolutePath);
    return candidates.stream().min(comparator).orElse(candidates.get(0));
  }

  private static boolean isExactMatch(File file, String finalName) {
    return StringUtils.isNotBlank(finalName) && Objects.equals(file.getName(), finalName + JAR_SUFFIX);
  }
}
