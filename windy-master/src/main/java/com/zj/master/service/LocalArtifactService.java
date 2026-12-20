package com.zj.master.service;

import com.zj.contract.model.rpc.LocalArtifactUploadResult;
import com.zj.contract.support.exception.CommonException;
import com.zj.contract.support.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriUtils;

import javax.servlet.http.HttpServletRequest;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Objects;
import java.util.UUID;

/**
 * master 内置制品库：未配置外部 maven 仓库时保存开发阶段构建产物并提供下载。
 *
 * <p>文件按 服务名/存储key/文件名 落本地磁盘，下载地址指向当前 master 实例；
 * 上传时边写盘边计算 SHA-256，与构建端摘要不一致直接拒绝。</p>
 */
@Slf4j
@Service
public class LocalArtifactService {

  private static final String DEFAULT_SERVICE = "unknown";
  private static final String KEY_PATTERN = "[a-zA-Z0-9]+";
  private static final String SHA256_PREFIX = "sha256:";
  private static final int BUFFER_SIZE = 8192;

  private final File storageRoot;

  public LocalArtifactService(
      @Value("${windy.artifact.local.path:${user.home}/.windy/artifacts}") String storagePath) {
    this.storageRoot = new File(storagePath);
  }

  public LocalArtifactUploadResult save(String serviceName, String fileName, String expectedDigest,
      HttpServletRequest request) {
    String service = safeSegment(serviceName, DEFAULT_SERVICE);
    String name = resolveFileName(fileName);
    String key = UUID.randomUUID().toString().replace("-", "");
    File targetDir = new File(new File(storageRoot, service), key);
    if (!targetDir.exists() && !targetDir.mkdirs()) {
      throw new CommonException(ErrorCode.ERROR.getCode(), "创建制品存储目录失败", 500);
    }
    File partFile = new File(targetDir, name + ".part");
    File targetFile = new File(targetDir, name);
    try {
      long size = 0L;
      MessageDigest digest = newSha256();
      try (InputStream inputStream = request.getInputStream();
           OutputStream outputStream = new FileOutputStream(partFile)) {
        byte[] buffer = new byte[BUFFER_SIZE];
        int read;
        while ((read = inputStream.read(buffer)) != -1) {
          outputStream.write(buffer, 0, read);
          digest.update(buffer, 0, read);
          size += read;
        }
      }
      String actualDigest = SHA256_PREFIX + toHex(digest.digest());
      String normalizedExpected = normalizeDigest(expectedDigest);
      if (StringUtils.isNotBlank(normalizedExpected)
          && !normalizedExpected.equalsIgnoreCase(actualDigest)) {
        deleteQuietly(partFile);
        throw new CommonException(ErrorCode.ERROR.getCode(), "制品摘要校验失败", 400);
      }
      if (!partFile.renameTo(targetFile)) {
        deleteQuietly(partFile);
        throw new CommonException(ErrorCode.ERROR.getCode(), "制品文件保存失败", 500);
      }
      String filePath = service + "/" + key + "/" + name;
      LocalArtifactUploadResult result = new LocalArtifactUploadResult();
      result.setRepoUrl(buildRepoUrl(request, service, key, name));
      result.setFilePath(filePath);
      result.setFileName(name);
      result.setDigest(actualDigest);
      result.setSize(size);
      log.info("save local artifact success service={} filePath={} size={}", service, filePath, size);
      return result;
    } catch (CommonException e) {
      throw e;
    } catch (IOException e) {
      deleteQuietly(partFile);
      throw new CommonException(ErrorCode.ERROR.getCode(), "制品保存失败: " + e.getMessage(), 500);
    }
  }

  public File resolveDownloadFile(String serviceName, String key, String fileName) {
    if (StringUtils.isBlank(serviceName) || StringUtils.isBlank(key) || StringUtils.isBlank(fileName)
        || !key.matches(KEY_PATTERN)) {
      return null;
    }
    String service = safeSegment(serviceName, null);
    String name = resolveDownloadName(fileName);
    if (StringUtils.isBlank(service) || StringUtils.isBlank(name)) {
      return null;
    }
    File file = new File(new File(new File(storageRoot, service), key), name);
    if (!file.isFile()) {
      return null;
    }
    try {
      String rootPath = storageRoot.getCanonicalPath();
      String filePath = file.getCanonicalPath();
      if (!filePath.startsWith(rootPath + File.separator)) {
        log.warn("local artifact path illegal name={}", fileName);
        return null;
      }
    } catch (IOException e) {
      return null;
    }
    return file;
  }

  private String buildRepoUrl(HttpServletRequest request, String service, String key, String name) {
    String scheme = request.getScheme();
    String host = request.getHeader("Host");
    if (StringUtils.isBlank(host)) {
      host = request.getServerName() + ":" + request.getServerPort();
    }
    String encodedName = UriUtils.encodePathSegment(name, "UTF-8");
    return scheme + "://" + host + "/v1/devops/artifact/local/download/" + service + "/" + key
        + "/" + encodedName;
  }

  private String safeSegment(String value, String defaultValue) {
    if (StringUtils.isBlank(value)) {
      return defaultValue;
    }
    String safe = value.trim().replaceAll("[\\\\/:*?\"<>|\\s]", "_");
    if (".".equals(safe) || "..".equals(safe)) {
      return defaultValue;
    }
    return safe;
  }

  private String resolveFileName(String fileName) {
    if (StringUtils.isBlank(fileName)) {
      throw new CommonException(ErrorCode.ERROR.getCode(), "制品文件名不能为空", 400);
    }
    String name = resolveDownloadName(fileName);
    if (StringUtils.isBlank(name)) {
      throw new CommonException(ErrorCode.ERROR.getCode(), "制品文件名不合法", 400);
    }
    return name;
  }

  private String resolveDownloadName(String fileName) {
    String name = new File(fileName.trim()).getName().replace('\\', '_');
    if (StringUtils.isBlank(name) || ".".equals(name) || "..".equals(name)) {
      return null;
    }
    return name;
  }

  private static MessageDigest newSha256() {
    try {
      return MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException e) {
      throw new CommonException(ErrorCode.ERROR.getCode(), "不支持SHA-256算法", 500);
    }
  }

  private static String normalizeDigest(String digest) {
    if (StringUtils.isBlank(digest)) {
      return null;
    }
    String value = digest.trim();
    if (value.toLowerCase().startsWith(SHA256_PREFIX)) {
      return value;
    }
    return SHA256_PREFIX + value;
  }

  private static String toHex(byte[] bytes) {
    StringBuilder builder = new StringBuilder();
    for (byte item : bytes) {
      builder.append(String.format("%02x", item));
    }
    return builder.toString();
  }

  private static void deleteQuietly(File file) {
    if (Objects.nonNull(file) && file.exists() && !file.delete()) {
      log.warn("delete local artifact temp file failed path={}", file.getAbsolutePath());
    }
  }
}
