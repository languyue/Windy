package com.zj.domain.entity.bo.pipeline;

import lombok.Data;

/**
 * 服务级节点参数覆盖。
 *
 * <p>stageId 定位服务自己流水线里的阶段；nodeId 为空表示作用于该阶段内所有同 key 的节点，
 * 非空表示只覆盖指定节点。scope 取 inputs 时覆盖节点 paramList，取 assertions 时覆盖 compareInfo。</p>
 *
 * @author guyuelan
 */
@Data
public class NodeParamOverride {

  /**
   * 所属流水线ID，开发阶段多条流水线的参数覆盖互相隔离
   */
  private String pipelineId;

  /**
   * 阶段ID，必须在绑定流水线的阶段列表内
   */
  private String stageId;

  /**
   * 节点ID，为空表示该阶段所有同 key 的节点
   */
  private String nodeId;

  /**
   * 参数作用域 inputs / assertions
   */
  private String scope;

  /**
   * 参数名，inputs 对应 paramList 的键，assertions 对应 compareInfo 的 compareKey
   */
  private String key;

  /**
   * 覆盖值
   */
  private Object value;
}
