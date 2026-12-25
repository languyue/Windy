package com.zj.infrastructure.entity.po.service;

import com.baomidou.mybatisplus.annotation.TableName;
import com.zj.domain.entity.enums.EnvType;
import lombok.Data;

@Data
@TableName("environment")
public class DeployEnvironment {

  private Long id;

  /**
   * 环境Id
   */
  private String envId;

  /**
   * 环境名称
   */
  private String envName;

  /**
   * 环境编码
   */
  private String envCode;

  /**
   * 环境类别 1 统一环境 2 项目环境
   */
  private Integer envCategory;

  /**
   * 环境级别 1 开发 2 测试 3 预发 4 生产 9 自定义
   */
  private Integer envLevel;

  /**
   * 环境类型 {@link EnvType}
   */
  private Integer envType;

  /**
   * 环境状态 1 创建中 2 可用 3 停用 4 创建失败 5 已归档
   */
  private Integer envStatus;

  /**
   * 健康状态 0 未检测 1 正常 2 检测失败
   */
  private Integer healthStatus;

  /**
   * 最近检测时间
   */
  private Long lastCheckAt;

  /**
   * 最近检测信息
   */
  private String lastCheckMsg;

  /**
   * 环境执行的必要参数
   */
  private String envParams;

  /**
   * 注册中心列表 JSON
   */
  private String registryList;

  /**
   * 基线统一环境Id（项目环境）
   */
  private String baselineEnvId;

  /**
   * 兜底模式 0 无 1 K8S_SERVICE 2 REGISTRY_NAMESPACE
   */
  private Integer fallbackMode;

  /**
   * 到期时间（项目环境）
   */
  private Long expireAt;

  /**
   * 项目入口地址
   */
  private String entryUrl;

  /**
   * 备注
   */
  private String remark;

  /**
   * 负责人Id
   */
  private String ownerId;

  /**
   * 创建人Id
   */
  private String creatorId;

  /**
   * 创建时间
   */
  private Long createTime;

  /**
   * 修改时间
   */
  private Long updateTime;
}
