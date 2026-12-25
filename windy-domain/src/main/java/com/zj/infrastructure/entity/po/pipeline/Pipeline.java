package com.zj.infrastructure.entity.po.pipeline;

import lombok.Data;

/**
 * @author guyuelan
 * @since 2021/9/28
 */
@Data
public class Pipeline {

  private Long id;

  /**
   * 流水线Id
   * */
  private String pipelineId;

  /**
   * 流水线名称
   * */
  private String pipelineName;

  /**
   * 服务Id
   * */
  private String serviceId;

  /**
   * 流水线类型
   * */
  private Integer pipelineType;

  /**
   * 执行方式
   * */
  private Integer executeType;

  /**
   * 流水线配置
   * */
  private String config;

  /**
   * 流水线状态
   * */
  private Integer pipelineStatus;

  /**
   * 来源模版ID，手工创建为空
   * */
  private String templateId;

  /**
   * 模版名称快照
   * */
  private String templateName;

  /**
   * 流水线归属 system=全局默认 service=服务或应用专用
   * */
  private String scope;

  /**
   * 适用阶段 dev/staging/prod，手工流水线为空
   * */
  private String stage;

  /**
   * 创建时间
   * */
  private Long createTime;

  /**
   * 更新时间
   * */
  private Long updateTime;


}
