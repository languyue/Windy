package com.zj.contract.model.pipeline.node;

import lombok.Data;

/**
 * 制品上传节点上下文：由 master 从前置构建节点的执行记录中补齐，
 * client 直接在构建节点所在机器读取构建产物并上传为制品。
 *
 * @author guyuelan
 */
@Data
public class ArtifactUploadContext extends RequestContext {

  /**
   * 服务名称，上传内置制品库时使用
   */
  private String serviceName;

  /**
   * 构建节点使用的pom文件路径
   */
  private String pomPath;

  /**
   * 构建节点的部署目录（构建产物jar所在目录）
   */
  private String buildFilePath;

  /**
   * 构建时使用的版本号（-Drevision）
   */
  private String version;

  /**
   * 构建节点使用的maven安装目录
   */
  private String mavenPath;

  /**
   * 制品上传目标maven仓库地址（Release），为空时上传master内置制品库
   */
  private String mavenUrl;

  /**
   * 快照版本制品上传目标maven仓库地址（Snapshot），为空时复用 mavenUrl
   */
  private String mavenSnapshotUrl;

  /**
   * 制品上传目标maven仓库用户
   */
  private String mavenUser;

  /**
   * 制品上传目标maven仓库密码
   */
  private String mavenPassword;
}
