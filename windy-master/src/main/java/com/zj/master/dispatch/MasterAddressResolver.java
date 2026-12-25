package com.zj.master.dispatch;

import com.netflix.appinfo.ApplicationInfoManager;
import com.netflix.appinfo.InstanceInfo;
import com.zj.common.utils.IpUtils;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * 解析本 master 节点对外可达的注册地址（host:port）。
 *
 * <p>优先取 Eureka 注册信息里的 hostName + port，与 client 回调时按服务实例
 * host 匹配的规则保持一致；注册信息不可用时退化为本机 IP + 服务端口。</p>
 */
@Slf4j
@Component
public class MasterAddressResolver {

    private final ApplicationInfoManager applicationInfoManager;
    private final int serverPort;

    public MasterAddressResolver(ApplicationInfoManager applicationInfoManager,
                                 @Value("${server.port:8080}") int serverPort) {
        this.applicationInfoManager = applicationInfoManager;
        this.serverPort = serverPort;
    }

    public String resolve() {
        try {
            InstanceInfo info = Objects.isNull(applicationInfoManager) ? null
                    : applicationInfoManager.getInfo();
            if (Objects.nonNull(info)) {
                String host = StringUtils.isNotBlank(info.getHostName()) ? info.getHostName()
                        : info.getIPAddr();
                int port = info.getPort() > 0 ? info.getPort() : serverPort;
                if (StringUtils.isNotBlank(host) && port > 0) {
                    return host + ":" + port;
                }
            }
        } catch (Exception e) {
            log.warn("resolve master address from registry error, fallback to local ip", e);
        }
        return IpUtils.getLocalIP() + ":" + serverPort;
    }
}
