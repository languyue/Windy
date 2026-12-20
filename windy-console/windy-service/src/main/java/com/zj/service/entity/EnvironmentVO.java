package com.zj.service.entity;

import com.zj.contract.model.pipeline.RegistryConfig;
import java.util.List;
import lombok.Data;

/**
 * 环境视图对象，字段集合与前端 EnvVO 契约保持一致
 */
@Data
public class EnvironmentVO {

  private String envId;

  private String envName;

  private String envCode;

  /**
   * 1 统一环境 2 项目环境
   */
  private Integer envCategory;

  /**
   * 1 开发 2 测试 3 预发 4 生产 9 自定义
   */
  private Integer envLevel;

  /**
   * 1 SSH 2 K8S
   */
  private Integer envType;

  /**
   * 1 创建中 2 可用 3 停用 4 创建失败 5 已归档
   */
  private Integer envStatus;

  /**
   * 0 未检测 1 正常 2 检测失败
   */
  private Integer healthStatus;

  private String lastCheckAt;

  private String lastCheckMsg;

  /**
   * 连接参数（敏感字段脱敏）
   */
  private Object envParams;

  /**
   * 注册中心列表（密码脱敏）
   */
  private List<RegistryConfig> registryList;

  private String baselineEnvId;

  private String baselineEnvName;

  private String baselineEnvCode;

  private Integer baselineEnvType;

  private Integer fallbackMode;

  private String expireAt;

  private String entryUrl;

  private String remark;

  private String ownerId;

  private String ownerName;

  private String creatorId;

  private String creatorName;

  private Integer memberCount;

  private List<EnvironmentMemberVO> members;

  private Boolean canManage;

  private Boolean canRenew;

  private String createTime;

  private String updateTime;
}
