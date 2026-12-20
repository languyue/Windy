package com.zj.client.handler.pipeline.deploy.k8s;

import com.zj.client.handler.pipeline.deploy.DeployModeContext;
import com.zj.contract.model.pipeline.K8SAccessParams;
import com.zj.contract.model.pipeline.ServiceConfig;
import lombok.Builder;
import lombok.Data;

import java.util.Map;

/**
 * @author guyuelan
 * @since 2023/7/26
 */
@Data
@Builder
public class K8sDeployContext extends DeployModeContext {

  private String serviceName;

  private K8SAccessParams k8SAccessParams;

  private ServiceConfig serviceConfig;

  /**
   * 部署注入的环境变量（Pod env）
   */
  private Map<String, String> envVars;
}
