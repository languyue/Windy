package com.zj.infrastructure.entity.po.pipeline;

import lombok.Data;

/**
 * 服务阶段流水线绑定。
 *
 * @author guyuelan
 */
@Data
public class PipelineServiceBinding {

  private Long id;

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
   * 节点参数覆盖JSON
   */
  private String nodeParams;

  /**
   * 创建时间
   */
  private Long createTime;

  /**
   * 更新时间
   */
  private Long updateTime;
}
