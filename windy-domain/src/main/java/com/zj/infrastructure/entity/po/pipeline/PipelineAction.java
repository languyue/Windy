package com.zj.infrastructure.entity.po.pipeline;

import com.baomidou.mybatisplus.annotation.TableField;
import lombok.Data;

/**
 * @author guyuelan
 * @since 2023/3/27
 */
@Data
public class PipelineAction {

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
  private String headers;

  /**
   * 执行请求url
   */
  private String actionUrl;

  /**
   * post请求方式
   */
  private String bodyType;

  /**
   * HTTP 请求方式
   */
  private String method;

  /**
   * 节点执行脚本
   */
  private String script;

  /**
   * 执行请求参数
   */
  private String paramDetail;

  /**
   * 执行查询状态url
   */
  private String queryUrl;

  /**
   * 循环查询条件
   */
  private String queryExpression;

  /**
   * 查询结果比对条件
   */
  private String result;

  /**
   * 节点执行方式
   */
  private String executeType;

  /**
   * 执行定义 JSON（v2），列名为 definition
   */
  @TableField("definition")
  private String definitionJson;

  /**
   * 定义版本：1=旧结构，2=definition
   */
  private Integer definitionVersion;

  private Long createTime;

  private Long updateTime;
}
