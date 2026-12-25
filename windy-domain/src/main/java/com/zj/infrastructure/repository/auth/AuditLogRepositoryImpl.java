package com.zj.infrastructure.repository.auth;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.common.utils.OrikaUtil;
import com.zj.contract.model.rpc.PageSize;
import com.zj.domain.entity.bo.auth.AuditLogBO;
import com.zj.domain.entity.bo.auth.AuditLogQueryBO;
import com.zj.domain.repository.auth.IAuditLogCommandRepository;
import com.zj.infrastructure.entity.po.auth.AuditLog;
import com.zj.infrastructure.mapper.auth.AuditLogMapper;
import java.util.Collections;
import java.util.List;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Repository;

/**
 * 系统审计日志仓储实现。
 *
 * @author guyuelan
 */
@Repository
public class AuditLogRepositoryImpl extends ServiceImpl<AuditLogMapper, AuditLog> implements
    IAuditLogCommandRepository {

    @Override
    public PageSize<AuditLogBO> queryAuditLogs(AuditLogQueryBO query, int page, int size) {
        LambdaQueryWrapper<AuditLog> wrapper = buildWrapper(query);
        IPage<AuditLog> pageResult = page(new Page<>(page, size), wrapper);
        PageSize<AuditLogBO> result = new PageSize<>();
        result.setTotal(pageResult.getTotal());
        result.setData(OrikaUtil.convertList(pageResult.getRecords(), AuditLogBO.class));
        return result;
    }

    @Override
    public List<AuditLogBO> exportAuditLogs(AuditLogQueryBO query, int maxRows) {
        LambdaQueryWrapper<AuditLog> wrapper = buildWrapper(query);
        Page<AuditLog> exportPage = new Page<>(1, Math.max(maxRows, 1), false);
        List<AuditLog> records = page(exportPage, wrapper).getRecords();
        if (records == null || records.isEmpty()) {
            return Collections.emptyList();
        }
        return OrikaUtil.convertList(records, AuditLogBO.class);
    }

    @Override
    public Boolean createAuditLog(AuditLogBO auditLogBO) {
        AuditLog auditLog = OrikaUtil.convert(auditLogBO, AuditLog.class);
        return save(auditLog);
    }

    @Override
    public Integer deleteAuditLogsBefore(long createTimeBefore) {
        LambdaQueryWrapper<AuditLog> wrapper = Wrappers.lambdaQuery(AuditLog.class)
            .lt(AuditLog::getCreateTime, createTimeBefore);
        long count = count(wrapper);
        if (count <= 0) {
            return 0;
        }
        remove(wrapper);
        return (int) count;
    }

    private LambdaQueryWrapper<AuditLog> buildWrapper(AuditLogQueryBO query) {
        LambdaQueryWrapper<AuditLog> wrapper = Wrappers.lambdaQuery(AuditLog.class);
        if (query != null) {
            if (StringUtils.isNotBlank(query.getCategory())) {
                wrapper.eq(AuditLog::getCategory, query.getCategory().trim());
            }
            if (StringUtils.isNotBlank(query.getAction())) {
                wrapper.eq(AuditLog::getAction, query.getAction().trim());
            }
            if (StringUtils.isNotBlank(query.getOutcome())) {
                wrapper.eq(AuditLog::getOutcome, query.getOutcome().trim());
            }
            if (StringUtils.isNotBlank(query.getRiskLevel())) {
                wrapper.eq(AuditLog::getRiskLevel, query.getRiskLevel().trim());
            }
            if (StringUtils.isNotBlank(query.getClientIp())) {
                wrapper.like(AuditLog::getClientIp, query.getClientIp().trim());
            }
            if (query.getStartTime() != null) {
                wrapper.ge(AuditLog::getCreateTime, query.getStartTime());
            }
            if (query.getEndTime() != null) {
                wrapper.le(AuditLog::getCreateTime, query.getEndTime());
            }
            if (StringUtils.isNotBlank(query.getActor())) {
                String actor = query.getActor().trim();
                wrapper.and(w -> w.eq(AuditLog::getActorId, actor)
                    .or().like(AuditLog::getActorName, actor));
            }
            if (StringUtils.isNotBlank(query.getKeyword())) {
                String keyword = query.getKeyword().trim();
                wrapper.and(w -> w.like(AuditLog::getActorName, keyword)
                    .or().like(AuditLog::getTargetId, keyword)
                    .or().like(AuditLog::getTargetName, keyword)
                    .or().like(AuditLog::getRequestUri, keyword)
                    .or().like(AuditLog::getDetail, keyword));
            }
        }
        wrapper.orderByDesc(AuditLog::getCreateTime).orderByDesc(AuditLog::getId);
        return wrapper;
    }
}
