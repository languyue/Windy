package com.zj.domain.entity.bo.pipeline;

import lombok.Data;

import java.util.List;

/**
 * 状态查询请求配置：独立配置状态查询请求的请求方式、请求体类型与参数位置
 *
 * @author guyuelan
 * @since 2026/12/23
 */
@Data
public class HttpQueryConfig {

  /**
   * 查询请求方式，为空时按 GET 处理
   */
  private String method;

  /**
   * 查询请求体类型，支持 json / form-data / x-www-form-urlencoded
   */
  private String bodyType;

  /**
   * 查询请求参数列表，位置规则与触发请求一致
   */
  private List<ActionParam> paramList;
}
