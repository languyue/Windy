package com.zj.service.entity;

import com.zj.contract.model.pipeline.RegistryConfig;
import java.util.List;
import java.util.Map;
import lombok.Data;

@Data
public class EnvironmentCheckRequest {

  private String envId;

  private Integer envType;

  private Map<String, Object> envParams;

  private List<RegistryConfig> registryList;
}
