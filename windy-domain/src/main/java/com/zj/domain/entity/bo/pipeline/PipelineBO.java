package com.zj.domain.entity.bo.pipeline;

import com.zj.contract.model.pipeline.PipelineConfig;
import lombok.Data;

import java.util.List;

/**
 * @author guyuelan
 * @since 2021/9/28
 */
@Data
public class PipelineBO {

  public static final String SCOPE_SERVICE = "service";

  public static final String SCOPE_SYSTEM = "system";

  public static final String STAGE_DEV = "dev";

  public static final String STAGE_STAGING = "staging";

  public static final String STAGE_PROD = "prod";

  public static final String STAGE_PR = "pr";

  private Long id;

  /**
   * 流水线Id
   */
  private String pipelineId;

  /**
   * 流水线名称
   */
  private String pipelineName;

  /**
   * 服务Id
   */
  private String serviceId;

  /**
   * 服务名
   */
  private String ServiceName;

  /**
   * 流水线类型
   */
  private Integer pipelineType;

  /**
   * 执行方式
   * */
  private Integer executeType;

  /**
   * 流水线配置
   */
  private PipelineConfig pipelineConfig;

  /**
   * 流水线状态
   */
  private Integer pipelineStatus;

  /**
   * 来源模版ID，手工创建为空
   */
  private String templateId;

  /**
   * 模版名称快照
   */
  private String templateName;

  /**
   * 流水线归属 system=全局默认 service=服务或应用专用
   */
  private String scope;

  /**
   * 适用阶段 dev/staging/prod，手工流水线为空
   */
  private String stage;

  /**
   * 更新时间
   */
  private Long updateTime;

  private List<PipelineStageBO> stageList;
}
