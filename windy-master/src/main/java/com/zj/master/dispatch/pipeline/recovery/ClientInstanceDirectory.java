package com.zj.master.dispatch.pipeline.recovery;

import com.netflix.appinfo.InstanceInfo;
import com.netflix.discovery.shared.Application;
import com.netflix.eureka.registry.PeerAwareInstanceRegistry;
import com.zj.remote.discover.DiscoverService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * WindyClient 存活实例目录。
 *
 * <p>直读 Eureka Server 端注册表而不是 DiscoveryClient 缓存，并按最后一次续约时间过滤：
 * 30 秒内没有续约的实例视为失联，不进入存活集合。</p>
 */
@Slf4j
@Component
public class ClientInstanceDirectory {

    /**
     * 续约间隔 10 秒，连续 3 个周期没有心跳即判定失联
     */
    private static final long LEASE_EXPIRE_MILLIS = 30 * 1000L;

    private final PeerAwareInstanceRegistry instanceRegistry;
    private final AtomicInteger roundRobin = new AtomicInteger();

    public ClientInstanceDirectory(PeerAwareInstanceRegistry instanceRegistry) {
        this.instanceRegistry = instanceRegistry;
    }

    /**
     * 当前存活的 client 实例；注册表不可用时返回空列表，由调用方跳过失联判定
     */
    public List<ClientInstance> getAliveClients() {
        if (Objects.isNull(instanceRegistry)) {
            return Collections.emptyList();
        }
        try {
            Application application = instanceRegistry.getApplication(
                    DiscoverService.WINDY_Client.toUpperCase(), false);
            if (Objects.isNull(application) || Objects.isNull(application.getInstances())) {
                return Collections.emptyList();
            }
            long now = System.currentTimeMillis();
            List<ClientInstance> clients = new ArrayList<>();
            for (InstanceInfo instance : application.getInstances()) {
                if (Objects.isNull(instance.getLeaseInfo())
                        || now - instance.getLeaseInfo().getRenewalTimestamp() >= LEASE_EXPIRE_MILLIS) {
                    continue;
                }
                String ip = StringUtils.trimToNull(instance.getIPAddr());
                if (Objects.isNull(ip)) {
                    ip = StringUtils.trimToNull(instance.getHostName());
                }
                if (Objects.isNull(ip)) {
                    continue;
                }
                String host = StringUtils.trimToNull(instance.getHostName());
                if (Objects.isNull(host)) {
                    host = ip;
                }
                String address = instance.getPort() > 0 ? host + ":" + instance.getPort() : host;
                clients.add(new ClientInstance(ip, address));
            }
            return clients;
        } catch (Exception e) {
            log.warn("read alive client instances from registry error message={}", e.getMessage());
            return Collections.emptyList();
        }
    }

    public List<String> getAliveIps() {
        List<ClientInstance> clients = getAliveClients();
        List<String> ips = new ArrayList<>(clients.size());
        for (ClientInstance client : clients) {
            ips.add(client.getIp());
        }
        return ips;
    }

    public ClientInstance selectOne() {
        List<ClientInstance> clients = getAliveClients();
        if (clients.isEmpty()) {
            return null;
        }
        int index = Math.floorMod(roundRobin.getAndIncrement(), clients.size());
        return clients.get(index);
    }

    public ClientInstance findByIp(String ip) {
        if (StringUtils.isBlank(ip)) {
            return null;
        }
        for (ClientInstance client : getAliveClients()) {
            if (Objects.equals(ip, client.getIp())) {
                return client;
            }
        }
        return null;
    }
}
