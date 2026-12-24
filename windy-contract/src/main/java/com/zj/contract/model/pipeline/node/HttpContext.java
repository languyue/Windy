package com.zj.contract.model.pipeline.node;

import com.zj.contract.model.pipeline.ActionDefinition;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * @author guyuelan
 * @since 2022/5/25
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HttpContext extends RequestContext {

  private String url;

  /**
   * 请求体，按参数声明类型在组装阶段还原，客户端直接按对象序列化，不再包一层 JSON 字符串
   */
  private Map<String, Object> body;

  /**
   * 原始请求体文本（bodyType=raw 时直接发送）
   */
  private String rawBody;

  private String bodyType;

  private Map<String, String> headers;

  /**
   * HTTP 请求方式，空值按 POST 处理
   */
  private String method;

  /**
   * 按参数声明还原后的全部入参，供节点脚本通过 ctx.params 使用
   */
  private Map<String, Object> params;

  /**
   * 节点执行脚本，脚本返回 { data } 时直接作为结果，返回 { request } 时以覆盖后的请求发送
   */
  private String script;

  /**
   * 是否向请求体追加运行记录Id；v2 Action 明确为 false，历史 Action 为 null 保持追加行为
   */
  private Boolean injectRecordId;

  /**
   * 主请求响应的提取定义，client 收到响应后按此提取上下文变量
   */
  private List<ActionDefinition.ExtractDef> extracts;
}
