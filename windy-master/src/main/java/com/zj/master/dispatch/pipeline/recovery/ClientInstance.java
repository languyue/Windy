package com.zj.master.dispatch.pipeline.recovery;

import lombok.Getter;

/**
 * 存活 client 实例信息。
 *
 * <p>ip 用于失联判定与在途节点记录（与 dispatch_log.node_ip 同口径），
 * address 为注册的 host:port，用于直连下发与探活。</p>
 */
@Getter
public class ClientInstance {

    private final String ip;
    private final String address;

    public ClientInstance(String ip, String address) {
        this.ip = ip;
        this.address = address;
    }
}
