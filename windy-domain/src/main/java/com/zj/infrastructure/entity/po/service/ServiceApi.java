package com.zj.infrastructure.entity.po.service;

import com.baomidou.mybatisplus.annotation.TableField;
import lombok.Data;

/**
 * @author guyuelan
 * @since 2023/8/8
 */
@Data
public class ServiceApi {

  private Long id;

  private String apiId;

  /**
   * api名称
   * */
  private String apiName;

  /**
   * api 类型 http、dubbo
   * */
  private String type;

  /**
   * http方法
   * */
  private String method;

  /**
   * 父节点ID
   * */
  private String parentId;

  /**
   * api信息
   * type = http时api内容为uri
   * type = http时api内容为service#method
   * */
  @TableField("resource_path")
  private String resource;

  /**
   * 服务Id
   * */
  private String serviceId;

  /**
   * api描述
   * */
  private String description;

  /**
   * 是否是API 0 目录 1 api
   * */
  private Integer apiType;

  /**
   * 维护状态 1 开发中 2 已完成 3 已废弃
   * */
  private Integer status;

  /**
   * 请求参数
   * */
  private String requestParameter;

  /**
   * 响应参数
   * */
  private String responseParameter;

  private String bodyClass;

  private String resultClass;

  /**
   * 代码生成的类名
   * */
  private String className;

  /**
   * 代码生成的类方法名
   * */
  private String classMethod;

  /**
   * http 请求的Header
   */
  private String header;

  private Long createTime;

  private Long updateTime;
}
