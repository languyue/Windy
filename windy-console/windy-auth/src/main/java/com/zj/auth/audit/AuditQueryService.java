package com.zj.auth.audit;

import com.zj.common.utils.OrikaUtil;
import com.zj.contract.interaction.audit.AuditLogQueryRequest;
import com.zj.contract.interaction.audit.AuditLogView;
import com.zj.contract.model.rpc.PageSize;
import com.zj.domain.entity.bo.auth.AuditLogBO;
import com.zj.domain.entity.bo.auth.AuditLogQueryBO;
import com.zj.domain.repository.auth.IAuditLogQueryRepository;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;

/**
 * 审计日志查询与导出。
 *
 * @author guyuelan
 */
@Service
public class AuditQueryService {

    private static final int MAX_PAGE_SIZE = 200;

    private static final int MAX_EXPORT_LIMIT = 100000;

    private final IAuditLogQueryRepository auditLogQueryRepository;

    private final AuditProperties auditProperties;

    public AuditQueryService(IAuditLogQueryRepository auditLogQueryRepository,
        AuditProperties auditProperties) {
        this.auditLogQueryRepository = auditLogQueryRepository;
        this.auditProperties = auditProperties;
    }

    public PageSize<AuditLogView> query(AuditLogQueryRequest request, int page, int size) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        PageSize<AuditLogBO> boPage = auditLogQueryRepository.queryAuditLogs(toQueryBO(request),
            safePage, safeSize);
        PageSize<AuditLogView> viewPage = new PageSize<>();
        if (Objects.isNull(boPage)) {
            viewPage.setTotal(0);
            viewPage.setData(Collections.emptyList());
            return viewPage;
        }
        viewPage.setTotal(boPage.getTotal());
        viewPage.setData(Objects.isNull(boPage.getData()) ? Collections.emptyList()
            : OrikaUtil.convertList(boPage.getData(), AuditLogView.class));
        return viewPage;
    }

    public List<AuditLogView> export(AuditLogQueryRequest request) {
        int maxRows = Math.min(Math.max(auditProperties.getExportMaxRows(), 1), MAX_EXPORT_LIMIT);
        List<AuditLogBO> logs = auditLogQueryRepository.exportAuditLogs(toQueryBO(request), maxRows);
        if (Objects.isNull(logs) || logs.isEmpty()) {
            return Collections.emptyList();
        }
        return OrikaUtil.convertList(logs, AuditLogView.class);
    }

    private AuditLogQueryBO toQueryBO(AuditLogQueryRequest request) {
        AuditLogQueryBO query = new AuditLogQueryBO();
        if (Objects.isNull(request)) {
            return query;
        }
        query.setCategory(request.getCategory());
        query.setAction(request.getAction());
        query.setOutcome(request.getOutcome());
        query.setRiskLevel(request.getRiskLevel());
        query.setActor(request.getActor());
        query.setKeyword(request.getKeyword());
        query.setClientIp(request.getClientIp());
        query.setStartTime(request.getStartTime());
        query.setEndTime(request.getEndTime());
        return query;
    }
}
