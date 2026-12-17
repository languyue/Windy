package com.zj.contract.interaction.auth;

import java.util.List;
import lombok.Data;

/**
 * 创建 API Token 的请求。
 *
 * @author guyuelan
 */
@Data
public class CreateApiTokenRequest {

  /**
   * token 名称，便于识别用途
   */
  private String tokenName;

  /**
   * 授权范围类型：1 跟随用户全部权限，2 指定资源
   */
  private Integer scopeType;

  /**
   * scopeType 为 2 时生效的资源 ID 列表
   */
  private List<String> resourceIds;

  /**
   * 允许的 HTTP 方法列表，如 GET、POST；为空表示不限制操作。
   * 与 scopeType 正交：跟随全部资源也可以只授予只读操作。
   */
  private List<String> scopeOperates;

  /**
   * 有效天数，默认 90 天，最大 365 天
   */
  private Integer expireDays;
}
