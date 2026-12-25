package com.zj.auth.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditOperation;
import com.zj.auth.audit.AuditQueryService;
import com.zj.common.audit.AuditRiskLevel;
import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.interaction.audit.AuditLogQueryRequest;
import com.zj.contract.interaction.audit.AuditLogView;
import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.support.exception.ErrorCode;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import javax.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 系统审计日志查询与导出。
 *
 * @author guyuelan
 */
@RestController
@RequestMapping("/v1/devops/audit")
public class AuditLogRest {

    private static final DateTimeFormatter TIME_FORMATTER =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final DateTimeFormatter FILENAME_TIME_FORMATTER =
        DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private static final String[] CSV_HEADERS = {
        "事件ID", "链路ID", "时间", "类别", "动作", "结果", "风险级别", "操作人ID", "操作人",
        "操作人类型", "客户端IP", "请求方法", "请求URI", "操作对象类型", "操作对象ID",
        "操作对象名称", "错误码", "错误信息", "耗时(ms)", "详情"
    };

    private static final String CSV_HEADER_LINE = String.join(",", CSV_HEADERS);

    private static final int MAX_FORMULA_CHECK_LENGTH = 1;

    private final AuditQueryService auditQueryService;

    public AuditLogRest(AuditQueryService auditQueryService) {
        this.auditQueryService = auditQueryService;
    }

    /**
     * 按条件分页查询审计日志
     */
    @GetMapping("/logs")
    @RequiresPermission(PermissionPoint.AUDIT_READ)
    public ResponseMeta<PageSize<AuditLogView>> query(AuditLogQueryRequest query,
        @RequestParam(value = "page", defaultValue = "1") Integer page,
        @RequestParam(value = "size", defaultValue = "20") Integer size) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, auditQueryService.query(query, page, size));
    }

    /**
     * 按条件导出审计日志为 CSV（UTF-8 BOM，便于 Excel 直接打开）
     */
    @GetMapping("/logs/export")
    @RequiresPermission(PermissionPoint.AUDIT_READ)
    @AuditOperation(category = AuditCategory.ADMIN, action = "audit.export",
        targetType = "AUDIT_LOG", riskLevel = AuditRiskLevel.LOW)
    public void export(AuditLogQueryRequest query, HttpServletResponse response) throws IOException {
        List<AuditLogView> logs = auditQueryService.export(query);
        response.setContentType("text/csv;charset=UTF-8");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        String filename = "audit-logs-" + FILENAME_TIME_FORMATTER.format(LocalDateTime.now())
            + ".csv";
        response.setHeader("Content-Disposition", "attachment; filename=\"" + filename + "\"");
        Writer writer = response.getWriter();
        writer.write('\uFEFF');
        writer.write(CSV_HEADER_LINE);
        writer.write("\r\n");
        for (AuditLogView log : logs) {
            writer.write(buildCsvLine(log));
            writer.write("\r\n");
        }
        writer.flush();
    }

    private String buildCsvLine(AuditLogView log) {
        StringBuilder line = new StringBuilder();
        appendCell(line, log.getEventId()).append(',');
        appendCell(line, log.getTraceId()).append(',');
        appendCell(line, formatTime(log.getCreateTime())).append(',');
        appendCell(line, log.getCategory()).append(',');
        appendCell(line, log.getAction()).append(',');
        appendCell(line, log.getOutcome()).append(',');
        appendCell(line, log.getRiskLevel()).append(',');
        appendCell(line, log.getActorId()).append(',');
        appendCell(line, log.getActorName()).append(',');
        appendCell(line, log.getActorType()).append(',');
        appendCell(line, log.getClientIp()).append(',');
        appendCell(line, log.getRequestMethod()).append(',');
        appendCell(line, log.getRequestUri()).append(',');
        appendCell(line, log.getTargetType()).append(',');
        appendCell(line, log.getTargetId()).append(',');
        appendCell(line, log.getTargetName()).append(',');
        appendCell(line, log.getErrorCode()).append(',');
        appendCell(line, log.getErrorMessage()).append(',');
        appendCell(line, Objects.isNull(log.getDurationMs()) ? null
            : String.valueOf(log.getDurationMs())).append(',');
        appendCell(line, log.getDetail());
        return line.toString();
    }

    /**
     * CSV 单元格转义：防公式注入并处理引号、逗号、换行
     */
    private StringBuilder appendCell(StringBuilder line, String value) {
        if (Objects.isNull(value) || value.isEmpty()) {
            return line;
        }
        String cell = value;
        char firstChar = cell.charAt(0);
        if (cell.length() >= MAX_FORMULA_CHECK_LENGTH
            && (firstChar == '=' || firstChar == '+' || firstChar == '-'
                || firstChar == '@' || firstChar == '\t' || firstChar == '\r')) {
            cell = "'" + cell;
        }
        if (cell.indexOf('"') >= 0 || cell.indexOf(',') >= 0 || cell.indexOf('\n') >= 0
            || cell.indexOf('\r') >= 0) {
            cell = "\"" + cell.replace("\"", "\"\"") + "\"";
        }
        return line.append(cell);
    }

    private String formatTime(Long createTime) {
        if (Objects.isNull(createTime)) {
            return null;
        }
        return TIME_FORMATTER.format(
            Instant.ofEpochMilli(createTime).atZone(ZoneId.systemDefault()));
    }
}
