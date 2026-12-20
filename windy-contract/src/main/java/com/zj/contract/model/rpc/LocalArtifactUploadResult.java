package com.zj.contract.model.rpc;

import lombok.Data;

/**
 * master 内置制品库上传结果。
 *
 * <p>未配置 maven 仓库时 client 构建完成后把制品上传到 master 本地存储，
 * repoUrl 为 master 提供的下载地址，部署节点按该地址下载并校验摘要。</p>
 */
@Data
public class LocalArtifactUploadResult {

  /**
   * 制品下载地址
   */
  private String repoUrl;

  /**
   * 制品在制品库中的相对路径
   */
  private String filePath;

  /**
   * 制品文件名
   */
  private String fileName;

  /**
   * 制品SHA-256摘要，格式 sha256:hex
   */
  private String digest;

  /**
   * 制品文件大小(字节)
   */
  private Long size;
}
