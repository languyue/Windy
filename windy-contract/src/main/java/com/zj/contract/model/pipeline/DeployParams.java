package com.zj.contract.model.pipeline;

import lombok.Data;

import java.util.Map;

@Data
public class DeployParams {

    private SSHParams sshParams;

    private K8SAccessParams k8SAccessParams;

    private ServiceConfig serviceConfig;

    /**
     * 环境变量（环境配置变量与内置变量，部署时注入运行环境）
     */
    private Map<String, String> envVars;

    /**
     * 环境编码，用于兜底路由与目录隔离
     */
    private String envCode;
}
