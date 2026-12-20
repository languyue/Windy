package com.zj.contract.model.pipeline.node;

import com.zj.contract.model.pipeline.DeployParams;
import lombok.Data;

/**
 * @author guyuelan
 * @since 2023/6/15
 */
@Data
public class DeployContext extends RequestContext{

  private String envId;

  private DeployParams params;

  private Integer deployType;

  private Integer serverPort;

  private String imageName;

  private String buildFilePath;

  private String artifactId;

  private String artifactVersion;

  private String artifactType;

  private String artifactDigest;

  private String artifactRepoUrl;

  private String artifactFilePath;

  private String artifactFileName;

  private String mavenUrl;

  private String mavenUser;

  private String mavenPassword;

}
