package com.zj.contract.model.pipeline;

import lombok.Data;

/**
 * 环境关联的注册中心配置（Nacos / Zookeeper）。
 *
 * @author guyuelan
 */
@Data
public class RegistryConfig {

    /**
     * 注册中心类型：NACOS / ZOOKEEPER
     */
    private String type;

    /**
     * 注册中心名称
     */
    private String name;

    /**
     * 服务地址
     */
    private String serverAddr;

    /**
     * 命名空间（Nacos）或根路径（Zookeeper）
     */
    private String namespace;

    /**
     * 分组
     */
    private String group;

    /**
     * 访问用户名
     */
    private String username;

    /**
     * 访问密码（敏感，接口返回时脱敏）
     */
    private String password;
}
