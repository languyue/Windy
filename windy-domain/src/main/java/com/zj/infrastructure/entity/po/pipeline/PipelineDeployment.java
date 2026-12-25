package com.zj.infrastructure.entity.po.pipeline;

import lombok.Data;

/**
 * 环境部署记录。
 *
 * @author guyuelan
 */
@Data
public class PipelineDeployment {

  private Long id;

  /**
   * 部署记录ID
   */
  private String deploymentId;

  /**
   * 服务ID
   */
  private String serviceId;

  /**
   * 部署环境 dev/staging/prod
   */
  private String stage;

  /**
   * 部署的制品ID
   */
  private String artifactId;

  /**
   * 制品版本
   */
  private String artifactVersion;

  /**
   * 制品类型 JAR/IMAGE/DIST
   */
  private String artifactType;

  /**
   * 制品校验和
   */
  private String artifactDigest;

  /**
   * 部署状态 1已部署 2部署中 3部署失败 4已回滚
   */
  private Integer status;

  /**
   * 部署时间
   */
  private Long deployTime;

  /**
   * 操作人
   */
  private String operator;

  /**
   * 部署流水线执行记录ID
   */
  private String historyId;

  /**
   * 创建时间
   */
  private Long createTime;

  /**
   * 更新时间
   */
  private Long updateTime;
}
