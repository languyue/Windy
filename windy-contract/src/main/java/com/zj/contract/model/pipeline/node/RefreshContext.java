package com.zj.contract.model.pipeline.node;

import com.zj.contract.model.pipeline.ActionDefinition;
import com.zj.contract.model.pipeline.CompareParameter;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;
import java.util.Map;

/**
 * @author guyuelan
 * @since 2022/6/15
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RefreshContext {

  private String url;

  /**
   * 状态查询请求方式，为空时按 GET 处理
   */
  private String method;

  /**
   * 状态查询请求体类型，为空时按 json 处理
   */
  private String bodyType;

  /**
   * 状态查询请求体，Body 位置参数按声明类型还原后的结果
   */
  private Map<String, Object> body;

  /**
   * 状态查询原始请求体文本（bodyType=raw 时直接发送）
   */
  private String rawBody;

  private CompareParameter loopExpression;

  /**
   * 轮询等待数据就绪：状态查询 2xx 但比较字段缺失或值为 null 时继续轮询，空按 false 处理
   */
  private Boolean loopWaitReady;

  private Map<String, String> headers;

  private List<CompareParameter> compareConfig;

  /**
   * 运行记录Id，client 触发节点后回填，用于轮询任务状态；master 下发时不填。
   * */
  private String recordId;

  /**
   * 轮询间隔（秒），空按 5 秒
   */
  private Integer pollIntervalSeconds;

  /**
   * 轮询超时（毫秒），空沿用全局配置
   */
  private Long pollTimeoutMs;

  /**
   * 轮询退避策略：fixed / exponential，空按 fixed
   */
  private String pollBackoff;

  /**
   * 轮询响应的提取定义，轮询结束后写入节点上下文
   */
  private List<ActionDefinition.ExtractDef> extracts;

  /**
   * 触发阶段提取出的触发上下文，client 在 queryStatus 时使用，同时随续查上下文回传 master，
   * client 失联后 master 重组节点恢复轮询时下发给新 client 复用
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  private Map<String, Object> triggerContext;
}
