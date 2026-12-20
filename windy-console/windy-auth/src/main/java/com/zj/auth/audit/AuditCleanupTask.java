package com.zj.auth.audit;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditEvent;
import com.zj.common.audit.AuditOutcome;
import com.zj.common.audit.AuditRiskLevel;
import com.zj.domain.repository.auth.IAuditLogCommandRepository;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 审计日志留存清理任务，按保留天数定期删除过期记录，满足等保留存周期要求。
 *
 * @author guyuelan
 */
@Slf4j
@Component
public class AuditCleanupTask {

    private static final long MILLIS_PER_DAY = 24L * 60 * 60 * 1000;

    private final IAuditLogCommandRepository auditLogRepository;

    private final AuditProperties auditProperties;

    private final AuditService auditService;

    public AuditCleanupTask(IAuditLogCommandRepository auditLogRepository,
        AuditProperties auditProperties, AuditService auditService) {
        this.auditLogRepository = auditLogRepository;
        this.auditProperties = auditProperties;
        this.auditService = auditService;
    }

    @Scheduled(cron = "${windy.audit.cleanup-cron:0 30 3 * * ?}")
    public void cleanupExpiredLogs() {
        int retentionDays = auditProperties.getRetentionDays();
        if (retentionDays <= 0) {
            log.warn("audit retention days is {}, skip cleanup", retentionDays);
            return;
        }
        try {
            long before = System.currentTimeMillis() - retentionDays * MILLIS_PER_DAY;
            Integer deleted = auditLogRepository.deleteAuditLogsBefore(before);
            int deletedCount = deleted == null ? 0 : deleted;
            log.info("audit log cleanup finished, retentionDays={} deleted={}", retentionDays,
                deletedCount);
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("retentionDays", retentionDays);
            detail.put("deletedCount", deletedCount);
            auditService.record(new AuditEvent()
                .setCategory(AuditCategory.SYSTEM)
                .setAction("audit.cleanup")
                .setOutcome(AuditOutcome.SUCCESS)
                .setRiskLevel(AuditRiskLevel.LOW)
                .setActorType("SYSTEM")
                .setActorName("system")
                .setDetail(auditService.serializeDetail(detail)));
        } catch (Exception e) {
            log.error("audit log cleanup failed", e);
            auditService.record(new AuditEvent()
                .setCategory(AuditCategory.SYSTEM)
                .setAction("audit.cleanup")
                .setOutcome(AuditOutcome.FAILURE)
                .setRiskLevel(AuditRiskLevel.LOW)
                .setActorType("SYSTEM")
                .setActorName("system")
                .setErrorMessage(e.getMessage()));
        }
    }
}
