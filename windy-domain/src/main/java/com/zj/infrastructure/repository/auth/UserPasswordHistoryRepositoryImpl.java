package com.zj.infrastructure.repository.auth;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.auth.UserPasswordHistoryBO;
import com.zj.domain.repository.auth.IUserPasswordHistoryRepository;
import com.zj.infrastructure.entity.po.auth.UserPasswordHistory;
import com.zj.infrastructure.mapper.auth.UserPasswordHistoryMapper;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;

/**
 * 用户历史密码仓储实现。
 *
 * @author guyuelan
 */
@Repository
public class UserPasswordHistoryRepositoryImpl extends
    ServiceImpl<UserPasswordHistoryMapper, UserPasswordHistory> implements
    IUserPasswordHistoryRepository {

    @Override
    public List<UserPasswordHistoryBO> getRecentPasswords(String userId, int limit) {
        if (limit <= 0) {
            return Collections.emptyList();
        }
        List<UserPasswordHistory> histories = list(Wrappers.lambdaQuery(UserPasswordHistory.class)
            .eq(UserPasswordHistory::getUserId, userId)
            .orderByDesc(UserPasswordHistory::getCreateTime)
            .orderByDesc(UserPasswordHistory::getId)
            .last("LIMIT " + limit));
        if (histories == null || histories.isEmpty()) {
            return Collections.emptyList();
        }
        return OrikaUtil.convertList(histories, UserPasswordHistoryBO.class);
    }

    @Override
    public Boolean createPasswordHistory(UserPasswordHistoryBO passwordHistoryBO) {
        UserPasswordHistory entity = OrikaUtil.convert(passwordHistoryBO, UserPasswordHistory.class);
        if (entity.getCreateTime() == null) {
            entity.setCreateTime(System.currentTimeMillis());
        }
        return save(entity);
    }

    @Override
    public Integer trimPasswords(String userId, int keepSize) {
        int keep = Math.max(keepSize, 0);
        List<UserPasswordHistory> histories = list(Wrappers.lambdaQuery(UserPasswordHistory.class)
            .eq(UserPasswordHistory::getUserId, userId)
            .orderByDesc(UserPasswordHistory::getCreateTime)
            .orderByDesc(UserPasswordHistory::getId));
        if (histories == null || histories.size() <= keep) {
            return 0;
        }
        List<Long> removeIds = histories.subList(keep, histories.size()).stream()
            .map(UserPasswordHistory::getId)
            .collect(Collectors.toList());
        removeByIds(removeIds);
        return removeIds.size();
    }

    @Override
    public Integer deleteByUserId(String userId) {
        return remove(Wrappers.lambdaQuery(UserPasswordHistory.class)
            .eq(UserPasswordHistory::getUserId, userId)) ? 1 : 0;
    }
}
