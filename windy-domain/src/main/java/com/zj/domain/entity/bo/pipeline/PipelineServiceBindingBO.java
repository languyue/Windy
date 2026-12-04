package com.zj.domain.entity.bo.pipeline;

import lombok.Data;

import java.util.List;

/**
 * 服务阶段流水线绑定。
 *
 * <p>一个服务在一个阶段只绑定一条流水线，重复复制同阶段会覆盖绑定关系，
 * 旧流水线保留但不再参与该阶段。</p>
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
   * 该阶段使用的流水线
   */
  private String pipelineId;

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
