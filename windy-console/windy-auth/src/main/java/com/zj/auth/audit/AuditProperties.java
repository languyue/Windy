package com.zj.auth.audit;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 系统审计配置。
 *
 * @author guyuelan
 */
@Data
@ConfigurationProperties(prefix = "windy.audit")
public class AuditProperties {

    /**
     * 是否开启审计记录
     */
    private boolean enabled = true;

    /**
     * 审计日志留存天数，超过该天数的记录由定时任务清理
     */
    private int retentionDays = 30;

    /**
     * 单次导出最大条数
     */
    private int exportMaxRows = 10000;

    /**
     * 留存清理定时任务 cron 表达式
     */
    private String cleanupCron = "0 30 3 * * ?";
}
