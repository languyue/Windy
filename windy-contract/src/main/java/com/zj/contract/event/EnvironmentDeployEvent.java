package com.zj.contract.event;

import lombok.Data;

import java.io.Serializable;

/**
 * 环境部署完成事件。
 *
 * <p>master 只负责宣告"某个部署节点部署到了某个环境且结果如何"，环境已部署应用、兜底视图
 * 同步这些属于 console 的环境管理规则，因此由 master 通过 {@code IConsoleInvoker} 投递给
 * console 自行更新。</p>
 *
 * @author guyuelan
 */
@Data
public class EnvironmentDeployEvent implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 部署目标环境ID
     */
    private String envId;

    /**
     * 本次执行的历史ID
     */
    private String historyId;

    /**
     * 服务ID
     */
    private String serviceId;

    /**
     * 服务名称
     */
    private String serviceName;

    /**
     * 部署版本
     */
    private String version;

    /**
     * 部署是否成功
     */
    private Boolean success;

    /**
     * 部署完成时间（毫秒时间戳）
     */
    private Long deployTime;

    /**
     * 本次部署分配的端口（SSH 项目环境）
     */
    private Integer port;

    /**
     * 部署结果信息
     */
    private String message;
}
