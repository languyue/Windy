package com.zj.domain.entity.bo.pipeline;

import com.zj.contract.model.pipeline.ActionDefinition;
import com.zj.contract.model.pipeline.CompareParameter;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * @author guyuelan
 * @since 2023/3/27
 */
@Data
public class PipelineActionBO {

  private Long id;

  /**
   * 执行动作Id
   */
  private String actionId;

  /**
   * 执行动作名称
   */
  private String actionName;

  /**
   * 所属节点Id
   */
  private String nodeId;

  /**
   * 描述
   */
  private String description;

  /**
   * 请求的header
   */
  private Map<String, String> headers;

  /**
   * 触发执行请求url
   */
  private String actionUrl;

  /**
   * post请求方式
   */
  private String bodyType;

  /**
   * HTTP 请求方式，为空时按 POST 处理
   */
  private String method;

  /**
   * 节点执行脚本，为空时直接按 UI 配置发起 HTTP 请求
   */
  private String script;

  /**
   * 触发任务的参数列表
   */
  private List<ActionParam> paramList;

  /**
   * 查询任务状态地址
   */
  private String queryUrl;

  private CompareParameter loopExpression;

  /**
   * 状态查询请求配置，为空时按 GET 查询 queryUrl
   */
  private HttpQueryConfig queryConfig;

  /**
   * 查询结果状态比较逻辑
   */
  private List<CompareParameter> compareResults;

  /**
   * 节点执行方式
   */
  private String executeType;

  /**
   * v2 执行定义，definitionVersion=2 时以此为准
   */
  private ActionDefinition definition;

  /**
   * 定义版本：1=旧结构（actionUrl/paramList/compareResults），2=definition
   */
  private Integer definitionVersion;

  private Long createTime;

  private Long updateTime;
}
