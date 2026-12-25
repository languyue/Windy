package com.zj.infrastructure.entity.po.pipeline;

import lombok.Data;

/**
 * @author guyuelan
 * @since 2021/9/28
 */
@Data
public class PipelineHistory {

  private Long id;

  /**
   * 历史Id
   * */
  private String historyId;

  /**
   * 流水线Id
   * */
  private String pipelineId;

  /**
   * 执行归属的服务ID，系统共享流水线按服务隔离历史
   * */
  private String serviceId;

  /**
   * 流水线归属 system=全局默认 service=服务或应用专用
   * */
  private String scope;

  /**
   * 适用阶段 dev/staging/prod，手工流水线为空
   * */
  private String stage;

  /**
   * 关联PR记录Id
   * */
  private String prId;

  /**
   * 流水线名称
   * */
  private String pipelineName;

  /**
   * 流水线执行的分支
   * */
  private String branch;

  /**
   * 流水线配置
   * */
  private String config;

  /**
   * 流水线结果
   * */
  private Integer pipelineStatus;

  /**
   * 执行人
   * */
  private String executor;

  /**
   * 运行分支的提交ID
   * */
  private String commitId;

  /**
   * 提交人
   * */
  private String commitUser;

  /**
   * 提交说明
   * */
  private String commitMessage;

  /**
   * 当前或最后执行的阶段ID
   * */
  private String currentStageId;

  /**
   * 执行时的阶段拓扑快照 JSON
   * */
  private String stageSnapshot;

  /**
   * 构建产出的制品ID
   * */
  private String artifactId;

  /**
   * 制品版本
   * */
  private String artifactVersion;

  /**
   * 制品类型 JAR/IMAGE/DIST
   * */
  private String artifactType;

  /**
   * 制品校验和
   * */
  private String artifactDigest;

  /**
   * 运行开始时间
   * */
  private Long startTime;

  /**
   * 运行结束时间
   * */
  private Long endTime;

  /**
   * 运行耗时(毫秒)
   * */
  private Long duration;

  /**
   * 触发来源 1手动 2代码提交 3定时 4重跑 5回滚
   * */
  private Integer triggerType;

  /**
   * 创建时间
   * */
  private Long createTime;

  /**
   * 创建时间
   * */
  private Long updateTime;
}
