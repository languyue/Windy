package com.zj.auth.audit;

import com.zj.common.utils.OrikaUtil;
import com.zj.contract.interaction.audit.AuditLogQueryRequest;
import com.zj.contract.interaction.audit.AuditLogView;
import com.zj.contract.model.rpc.PageSize;
import com.zj.domain.entity.bo.auth.AuditLogBO;
import com.zj.domain.entity.bo.auth.AuditLogQueryBO;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.repository.auth.IAuditLogQueryRepository;
import com.zj.domain.repository.auth.IUserQueryRepository;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang.StringUtils;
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

    private final IUserQueryRepository userRepository;

    public AuditQueryService(IAuditLogQueryRepository auditLogQueryRepository,
        AuditProperties auditProperties, IUserQueryRepository userRepository) {
        this.auditLogQueryRepository = auditLogQueryRepository;
        this.auditProperties = auditProperties;
        this.userRepository = userRepository;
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
        List<AuditLogView> views = Objects.isNull(boPage.getData()) ? Collections.emptyList()
            : OrikaUtil.convertList(boPage.getData(), AuditLogView.class);
        fillActorNames(views);
        viewPage.setData(views);
        return viewPage;
    }

    public List<AuditLogView> export(AuditLogQueryRequest request) {
        int maxRows = Math.min(Math.max(auditProperties.getExportMaxRows(), 1), MAX_EXPORT_LIMIT);
        List<AuditLogBO> logs = auditLogQueryRepository.exportAuditLogs(toQueryBO(request), maxRows);
        if (Objects.isNull(logs) || logs.isEmpty()) {
            return Collections.emptyList();
        }
        List<AuditLogView> views = OrikaUtil.convertList(logs, AuditLogView.class);
        fillActorNames(views);
        return views;
    }

    /**
     * 操作人落库的是用户ID，展示按昵称优先规则回填展示名，查不到用户时保留原有操作人名称
     */
    private void fillActorNames(List<AuditLogView> views) {
        if (CollectionUtils.isEmpty(views)) {
            return;
        }
        List<String> actorIds = views.stream().map(AuditLogView::getActorId)
            .filter(StringUtils::isNotBlank).distinct().collect(Collectors.toList());
        if (actorIds.isEmpty()) {
            return;
        }
        List<UserBO> users = userRepository.getUserByUserList(actorIds);
        if (CollectionUtils.isEmpty(users)) {
            return;
        }
        Map<String, String> nameMap = users.stream()
            .filter(user -> StringUtils.isNotBlank(user.getUserId()))
            .collect(Collectors.toMap(UserBO::getUserId, this::displayName,
                (oldValue, newValue) -> newValue));
        views.forEach(view -> {
            String name = nameMap.get(view.getActorId());
            if (StringUtils.isNotBlank(name)) {
                view.setActorName(name);
            }
        });
    }

    private String displayName(UserBO user) {
        if (StringUtils.isNotBlank(user.getNickName())) {
            return user.getNickName();
        }
        if (StringUtils.isNotBlank(user.getUserName())) {
            return user.getUserName();
        }
        return user.getUserId();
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
