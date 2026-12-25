package com.zj.pipeline.entity.dto;

import lombok.Data;

/**
 * 制品（Maven）仓库配置探测结果
 */
@Data
public class MavenConfigProbeResult {

  /**
   * 是否探测通过（仓库可达且凭据有效）
   */
  private boolean success;

  /**
   * 探测结果说明，失败时为具体原因
   */
  private String message;

  /**
   * 仓库返回的 HTTP 状态码，连接异常时为空
   */
  private Integer statusCode;

  public static MavenConfigProbeResult ok(String message, Integer statusCode) {
    MavenConfigProbeResult result = new MavenConfigProbeResult();
    result.setSuccess(true);
    result.setMessage(message);
    result.setStatusCode(statusCode);
    return result;
  }

  public static MavenConfigProbeResult fail(String message, Integer statusCode) {
    MavenConfigProbeResult result = new MavenConfigProbeResult();
    result.setSuccess(false);
    result.setMessage(message);
    result.setStatusCode(statusCode);
    return result;
  }
}
