package com.zj.service.entity;

import com.zj.contract.model.pipeline.RegistryConfig;
import java.util.List;
import java.util.Map;
import lombok.Data;

/**
 * 环境创建/更新请求（统一环境与项目环境共用一个入口，按 envCategory 与字段组合区分）
 */
@Data
public class EnvironmentSaveRequest {

  /**
   * 1 统一环境 2 项目环境
   */
  private Integer envCategory;

  private String envName;

  private String envCode;

  private Integer envLevel;

  private Integer envType;

  private Map<String, Object> envParams;

  private List<RegistryConfig> registryList;

  private String baselineEnvId;

  private Integer fallbackMode;

  private String expireAt;

  private String entryUrl;

  private String remark;

  private String ownerId;

  private List<EnvironmentMemberRequest> members;
}
