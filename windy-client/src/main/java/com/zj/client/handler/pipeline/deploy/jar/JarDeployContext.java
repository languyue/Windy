package com.zj.client.handler.pipeline.deploy.jar;

import com.zj.client.handler.pipeline.deploy.DeployModeContext;
import lombok.Builder;
import lombok.Data;

import java.util.Map;

/**
 * @author guyuelan
 * @since 2023/6/14
 */
@Data
@Builder
public class JarDeployContext extends DeployModeContext {

  private String localPath;

  private String sshIp;

  private Integer sshPort;

  private String sshUser;

  private String sshPassword;

  private String remotePath;

  private Integer servicePort;

  /**
   * 部署注入的环境变量（启动脚本 export）
   */
  private Map<String, String> envVars;

}
