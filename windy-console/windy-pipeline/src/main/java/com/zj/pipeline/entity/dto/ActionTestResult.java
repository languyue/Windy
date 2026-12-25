package com.zj.pipeline.entity.dto;

import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * Action 连接测试结果。
 *
 * @author guyuelan
 */
@Data
public class ActionTestResult {

  /**
   * 是否测试通过（2xx 且无异常）
   */
  private Boolean success;

  /**
   * HTTP 状态码
   */
  private Integer status;

  /**
   * 耗时（毫秒）
   */
  private Long durationMs;

  /**
   * 测试时间 yyyy-MM-dd HH:mm:ss
   */
  private String at;

  /**
   * 响应正文（超长截断）
   */
  private String response;

  /**
   * 失败原因
   */
  private String error;

  /**
   * 实际发起的 HTTP 请求（敏感凭据已脱敏）
   */
  private RequestInfo request;

  /**
   * 实际收到的 HTTP 响应详情（正文超长截断）
   */
  private ResponseInfo responseDetail;

  /**
   * 测试过程步骤
   */
  private List<TestStep> steps;

  /**
   * 状态查询（轮询）测试信息；未配置或未执行时为空
   */
  private PollInfo poll;

  /**
   * 请求快照
   */
  @Data
  public static class RequestInfo {

    private String method;

    private String url;

    private String bodyType;

    private Map<String, String> headers;

    private Object body;

    private String rawBody;
  }

  /**
   * 响应快照
   */
  @Data
  public static class ResponseInfo {

    private Integer status;

    private String statusText;

    private Map<String, String> headers;

    private String body;
  }

  /**
   * 状态查询（轮询）测试信息
   */
  @Data
  public static class PollInfo {

    /**
     * 是否已实际发起状态查询请求
     */
    private Boolean executed;

    /**
     * 状态查询是否成功（完成轮询判定：HTTP 2xx 且持续轮询条件不再成立）
     */
    private Boolean success;

    /**
     * 实际发起的轮询查询次数
     */
    private Integer attempts;

    /**
     * 最后一次轮询判定结果：CONTINUE 继续轮询，STOP 结束轮询，TIMEOUT 轮询超时
     */
    private String decision;

    /**
     * 最后一次查询响应是否仍满足持续轮询条件
     */
    private Boolean conditionMatched;

    /**
     * 是否因超过轮询超时时间结束
     */
    private Boolean timedOut;

    /**
     * 失败原因
     */
    private String error;

    /**
     * 实际发起的状态查询请求（敏感凭据已脱敏）
     */
    private RequestInfo request;

    /**
     * 状态查询响应详情（正文超长截断）
     */
    private ResponseInfo responseDetail;

    private String method;

    private String url;

    private Boolean reuseAuth;

    private String compareKey;

    private String valueType;

    private String operator;

    private String expectedValue;

    /**
     * 本次状态查询响应中按 compareKey 提取到的实际值
     */
    private Object actualValue;

    private Boolean advanced;

    private Integer intervalSec;

    private Integer timeoutSec;

    private String backoff;

    /**
     * 是否开启等待数据就绪（查询 2xx 但判定字段缺失/为 null 时继续轮询）
     */
    private Boolean waitForReady;
  }

  /**
   * 测试过程步骤
   */
  @Data
  public static class TestStep {

    private String name;

    private Boolean success;

    private String detail;

    private Long durationMs;
  }
}
