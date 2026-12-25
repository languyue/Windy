package com.zj.domain.entity.bo.pipeline;

import lombok.Data;

import java.util.List;

/**
 * 服务阶段流水线绑定。
 *
 * <p>一个服务在一个阶段只绑定一条流水线。开发阶段由服务自由选择可关联的流水线；
 * 预发/生产阶段 pipelineId 为空表示跟随该阶段的全局默认流水线，
 * 非空表示该服务使用了应用专用流水线。</p>
 *
 * @author guyuelan
 */
@Data
public class PipelineServiceBindingBO {

  /**
   * 服务ID
   */
  private String serviceId;

  /**
   * 阶段 dev/staging/prod
   */
  private String stage;

  /**
   * 该阶段使用的流水线，预发/生产为空表示跟随全局默认流水线
   */
  private String pipelineId;

  /**
   * 绑定模式，查询时计算返回：service=开发流水线 system=跟随阶段默认流水线 dedicated=应用专用流水线
   */
  private String mode;

  /**
   * 流水线名称，查询时从流水线表填充
   */
  private String pipelineName;

  /**
   * 节点参数覆盖
   */
  private List<NodeParamOverride> nodeParams;

  /**
   * 创建时间
   */
  private Long createTime;

  /**
   * 更新时间
   */
  private Long updateTime;
}
