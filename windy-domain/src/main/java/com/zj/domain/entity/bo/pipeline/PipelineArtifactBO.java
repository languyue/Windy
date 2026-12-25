package com.zj.domain.entity.bo.pipeline;

import lombok.Data;

import java.util.List;

/**
 * 不可变制品。
 *
 * <p>一次构建产出一份不可变制品，记录唯一版本、校验和与来源提交，
 * 供后续部署阶段跨环境复用；P1 先跑通 JAR。</p>
 *
 * @author guyuelan
 */
@Data
public class PipelineArtifactBO {

  /**
   * 制品ID
   */
  private String artifactId;

  /**
   * 服务ID
   */
  private String serviceId;

  /**
   * 制品版本
   */
  private String version;

  /**
   * 制品类型 JAR/IMAGE/DIST
   */
  private String type;

  /**
   * SHA-256 校验和
   */
  private String digest;

  /**
   * 文件大小(字节)
   */
  private Long size;

  /**
   * 制品仓库地址
   */
  private String repoUrl;

  /**
   * 制品存储路径
   */
  private String filePath;

  /**
   * 镜像名(IMAGE类型使用)
   */
  private String imageName;

  /**
   * 来源提交ID
   */
  private String commitId;

  /**
   * 来源提交人
   */
  private String commitUser;

  /**
   * 来源提交说明
   */
  private String commitMessage;

  /**
   * 来源分支
   */
  private String branch;

  /**
   * 来源流水线ID
   */
  private String pipelineId;

  /**
   * 来源流水线名称
   */
  private String pipelineName;

  /**
   * 来源执行记录ID
   */
  private String historyId;

  /**
   * 来源变更ID（code_change.change_id）
   */
  private String changeId;

  /**
   * 变更名称快照
   */
  private String changeName;

  /**
   * 关联需求类型（code_change.relation_type）
   */
  private String relationType;

  /**
   * 关联需求/缺陷ID
   */
  private String relationId;

  /**
   * 关联需求/缺陷名称快照
   */
  private String relationName;

  /**
   * 状态 1可用 2构建中 3构建失败 4已废弃
   */
  private Integer status;

  /**
   * 创建时间
   */
  private Long createTime;

  /**
   * 更新时间
   */
  private Long updateTime;

  /**
   * 部署记录，仅制品详情返回
   */
  private List<PipelineDeploymentBO> deployments;
}
