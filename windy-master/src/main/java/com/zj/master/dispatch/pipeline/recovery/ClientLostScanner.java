package com.zj.master.dispatch.pipeline.recovery;

import com.zj.common.utils.TraceUtils;
import com.zj.contract.rpc.IClientInvoker;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

/**
 * 失联检测扫描器。
 *
 * <p>只扫描内存中的在途节点，不做任何数据库查询；低频运行（默认 15 秒）。
 * 存活集合为空时整体跳过并告警，避免注册表异常导致批量误判。</p>
 */
@Slf4j
@Component
public class ClientLostScanner {

    private final InFlightNodeRegistry inFlightNodeRegistry;
    private final ClientInstanceDirectory clientInstanceDirectory;
    private final IClientLostRecoveryHandler recoveryHandler;
    private final IClientInvoker clientInvoker;
    private final long scanIntervalMs;
    private final long recoveryWindowMillis;

    public ClientLostScanner(InFlightNodeRegistry inFlightNodeRegistry,
                             ClientInstanceDirectory clientInstanceDirectory,
                             IClientLostRecoveryHandler recoveryHandler,
                             IClientInvoker clientInvoker,
                             @Value("${windy.client-lost.scan-interval-ms:15000}") long scanIntervalMs,
                             @Value("${windy.client-lost.recovery-window-seconds:120}") long recoveryWindowSeconds) {
        this.inFlightNodeRegistry = inFlightNodeRegistry;
        this.clientInstanceDirectory = clientInstanceDirectory;
        this.recoveryHandler = recoveryHandler;
        this.clientInvoker = clientInvoker;
        this.scanIntervalMs = scanIntervalMs;
        this.recoveryWindowMillis = recoveryWindowSeconds * 1000L;
    }

    @Scheduled(fixedDelayString = "${windy.client-lost.scan-interval-ms:15000}")
    public void scan() {
        long startMs = System.currentTimeMillis();
        try {
            TraceUtils.initTrace();
            List<InFlightNode> snapshot = inFlightNodeRegistry.snapshot();
            if (snapshot.isEmpty()) {
                return;
            }
            List<String> aliveIps = clientInstanceDirectory.getAliveIps();
            if (Objects.isNull(aliveIps) || aliveIps.isEmpty()) {
                log.warn("client registry has no alive client, skip lost detection inflightSize={}", snapshot.size());
                return;
            }
            long now = System.currentTimeMillis();
            for (InFlightNode node : snapshot) {
                try {
                    scanOne(node, aliveIps, now);
                } catch (Exception e) {
                    log.warn("scan client lost error historyId={} nodeId={}", node.getHistoryId(),
                            node.getNodeId(), e);
                }
            }
            log.debug("client lost scan finished inflightSize={} elapsedMs={}", snapshot.size(),
                    System.currentTimeMillis() - startMs);
        } catch (Exception e) {
            log.warn("client lost scan error", e);
        } finally {
            TraceUtils.removeTrace();
        }
    }

    private void scanOne(InFlightNode node, List<String> aliveIps, long now) {
        if (node.getState() != InFlightNode.LostState.NONE) {
            handleLostNode(node, now);
            return;
        }
        String clientIp = node.getClientIp();
        if (StringUtils.isBlank(clientIp) || aliveIps.contains(clientIp)) {
            return;
        }
        String clientAddress = node.getClientAddress();
        if (StringUtils.isNotBlank(clientAddress) && clientInvoker.pingClient(clientAddress)) {
            //注册表更新有延迟，探活可达时不判失联
            log.debug("client not in alive list but reachable by ping, skip lost detection historyId={} nodeId={} client={}",
                    node.getHistoryId(), node.getNodeId(), clientAddress);
            return;
        }
        if (node.markLost(now + recoveryWindowMillis)) {
            log.warn("client lost detected, enter recovery window historyId={} nodeId={} recordId={} executeType={} clientIp={} windowSeconds={}",
                    node.getHistoryId(), node.getNodeId(), node.getRecordId(), node.getExecuteType(),
                    clientIp, recoveryWindowMillis / 1000L);
        }
    }

    private void handleLostNode(InFlightNode node, long now) {
        if (recoveryHandler.isTimedOut(node, now)) {
            if (node.claimTimeout()) {
                log.warn("client lost node timed out, finalize historyId={} nodeId={} recordId={} state={}",
                        node.getHistoryId(), node.getNodeId(), node.getRecordId(), node.getState());
                recoveryHandler.handleTimeout(node);
            }
            return;
        }
        if (node.getState() == InFlightNode.LostState.LOST_WAITING
                && node.getRecoveryDeadline() > 0 && now >= node.getRecoveryDeadline()) {
            if (node.claimRecovery()) {
                log.warn("client lost recovery window expired, start recovery historyId={} nodeId={} recordId={} executeType={}",
                        node.getHistoryId(), node.getNodeId(), node.getRecordId(), node.getExecuteType());
                recoveryHandler.handleExpired(node);
            }
        }
    }
}
