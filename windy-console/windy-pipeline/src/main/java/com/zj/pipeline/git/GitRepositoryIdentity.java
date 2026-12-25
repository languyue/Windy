package com.zj.pipeline.git;

import java.util.Locale;

/**
 * Git仓库标识归一化：把不同协议的git地址统一成可比较的仓库全名。
 *
 * @author guyuelan
 */
public final class GitRepositoryIdentity {

  private GitRepositoryIdentity() {
  }

  public static String normalizeFullName(String fullName) {
    if (fullName == null) {
      return "";
    }
    String value = fullName.trim();
    while (value.startsWith("/")) {
      value = value.substring(1);
    }
    while (value.endsWith("/")) {
      value = value.substring(0, value.length() - 1);
    }
    return value.toLowerCase(Locale.ROOT);
  }

  /**
   * 从git地址提取仓库全名（owner/repo 或 GitLab 的 group/subgroup/repo），统一小写
   */
  public static String fullNameFromUrl(String gitUrl) {
    if (gitUrl == null || gitUrl.trim().isEmpty()) {
      return "";
    }
    String value = stripToPath(gitUrl);
    int slash = value.indexOf('/');
    if (slash <= 0 || slash == value.length() - 1) {
      return "";
    }
    return normalizeFullName(value.substring(slash + 1));
  }

  /**
   * 归一化git地址为 host/path 形式，用于不同协议地址的精确比较
   */
  public static String normalizeUrl(String gitUrl) {
    if (gitUrl == null || gitUrl.trim().isEmpty()) {
      return "";
    }
    return normalizeFullName(stripToPath(gitUrl));
  }

  /**
   * 提取仓库最后一段名称
   */
  public static String repoNameFromUrl(String gitUrl) {
    if (gitUrl == null || gitUrl.trim().isEmpty()) {
      return "";
    }
    String fullName = fullNameFromUrl(gitUrl);
    if (fullName.isEmpty()) {
      String value = normalizeFullName(gitUrl);
      int slash = value.lastIndexOf('/');
      return slash >= 0 ? value.substring(slash + 1) : value;
    }
    int index = fullName.lastIndexOf('/');
    return index >= 0 ? fullName.substring(index + 1) : fullName;
  }

  private static String stripToPath(String gitUrl) {
    String value = gitUrl.trim();
    int schemeIndex = value.indexOf("://");
    if (schemeIndex >= 0) {
      value = value.substring(schemeIndex + 3);
    } else if (value.startsWith("git@")) {
      int colon = value.indexOf(':');
      if (colon > 0) {
        value = value.substring(0, colon) + "/" + value.substring(colon + 1);
      }
    }
    int atIndex = value.indexOf('@');
    if (atIndex >= 0) {
      value = value.substring(atIndex + 1);
    }
    int queryIndex = value.indexOf('?');
    if (queryIndex >= 0) {
      value = value.substring(0, queryIndex);
    }
    int fragmentIndex = value.indexOf('#');
    if (fragmentIndex >= 0) {
      value = value.substring(0, fragmentIndex);
    }
    while (value.endsWith("/")) {
      value = value.substring(0, value.length() - 1);
    }
    if (value.toLowerCase(Locale.ROOT).endsWith(".git")) {
      value = value.substring(0, value.length() - 4);
    }
    return value;
  }
}
