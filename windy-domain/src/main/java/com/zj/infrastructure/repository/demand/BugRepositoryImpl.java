package com.zj.infrastructure.repository.demand;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.contract.model.rpc.PageSize;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.demand.BugBO;
import com.zj.domain.entity.bo.demand.BugQueryBO;
import com.zj.domain.entity.bo.demand.WorkItemQueryBO;
import com.zj.domain.entity.enums.BugStatus;
import com.zj.domain.entity.enums.WorkItemScope;
import com.zj.infrastructure.entity.po.demand.Bug;
import com.zj.infrastructure.mapper.demand.BugMapper;
import com.zj.domain.repository.demand.IBugCommandRepository;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Repository;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

@Repository
public class BugRepositoryImpl extends ServiceImpl<BugMapper, Bug> implements IBugCommandRepository {

    public static final String BUG_STATUS_COLUM_NAME = "status";
    public static final String BUG_ID_COLUMN_NAME = "bug_id";
    public static final String START_TIME_COLUMN_NAME = "start_time";
    public static final String UPDATE_TIME_COLUMN_NAME = "update_time";

    @Override
    public PageSize<BugBO> getUserBugs(BugQueryBO bugQueryBO) {
        if (Objects.nonNull(bugQueryBO.getSpaceIds()) && bugQueryBO.getSpaceIds().isEmpty()) {
            return emptyPageSize();
        }
        LambdaQueryWrapper<Bug> wrapper = Wrappers.lambdaQuery(Bug.class);
        Optional.ofNullable(bugQueryBO.getStatus()).ifPresent(status -> wrapper.eq(Bug::getStatus, status));
        if (StringUtils.isNotBlank(bugQueryBO.getProposer())) {
            wrapper.eq(Bug::getProposer, bugQueryBO.getProposer());
        }
        if (StringUtils.isNotBlank(bugQueryBO.getIterationId())) {
            wrapper.eq(Bug::getIterationId, bugQueryBO.getIterationId());
        }
        if (StringUtils.isNotBlank(bugQueryBO.getSpaceId())) {
            wrapper.eq(Bug::getSpaceId, bugQueryBO.getSpaceId());
        }
        if (CollectionUtils.isNotEmpty(bugQueryBO.getSpaceIds())) {
            wrapper.in(Bug::getSpaceId, bugQueryBO.getSpaceIds());
        }
        if (StringUtils.isNotBlank(bugQueryBO.getName())) {
            wrapper.eq(Bug::getBugName, bugQueryBO.getName());
        }
        if (StringUtils.isNotBlank(bugQueryBO.getAcceptor())) {
            wrapper.eq(Bug::getAcceptor, bugQueryBO.getAcceptor());
        }
        if (Objects.isNull(bugQueryBO.getStatus())) {
            wrapper.in(Bug::getStatus,
                    BugStatus.getNotHandleBugs().stream().map(BugStatus::getType).collect(Collectors.toList()));
        }
        wrapper.orderByDesc(Bug::getCreateTime);
        IPage<Bug> pageQuery = new Page<>(bugQueryBO.getPage(), bugQueryBO.getSize());
        return exchangePageSize(pageQuery, wrapper);
    }

    @Override
    public PageSize<BugBO> getUserRelatedBugs(BugQueryBO bugQueryBO) {
        if (Objects.nonNull(bugQueryBO.getSpaceIds()) && bugQueryBO.getSpaceIds().isEmpty()) {
            return emptyPageSize();
        }
        LambdaQueryWrapper<Bug> wrapper = Wrappers.lambdaQuery(Bug.class).eq(Bug::getAcceptor,
                bugQueryBO.getAcceptor());
        if (CollectionUtils.isNotEmpty(bugQueryBO.getSpaceIds())) {
            wrapper.in(Bug::getSpaceId, bugQueryBO.getSpaceIds());
        }
        Optional.ofNullable(bugQueryBO.getStatus()).ifPresent(status -> wrapper.eq(Bug::getStatus, status));
        if (Objects.isNull(bugQueryBO.getStatus())) {
            wrapper.in(Bug::getStatus,
                    BugStatus.getNotHandleBugs().stream().map(BugStatus::getType).collect(Collectors.toList()));
        }
        IPage<Bug> pageQuery = new Page<>(bugQueryBO.getPage(), bugQueryBO.getSize());
        return exchangePageSize(pageQuery, wrapper);
    }

    private PageSize<BugBO> emptyPageSize() {
        PageSize<BugBO> pageSize = new PageSize<>();
        pageSize.setTotal(0);
        pageSize.setData(Collections.emptyList());
        return pageSize;
    }

    private PageSize<BugBO> exchangePageSize(IPage<Bug> pageQuery, LambdaQueryWrapper<Bug> wrapper) {
        IPage<Bug> bugPage = page(pageQuery, wrapper);
        PageSize<BugBO> pageSize = new PageSize<>();
        pageSize.setTotal(bugPage.getTotal());
        if (CollectionUtils.isNotEmpty(bugPage.getRecords())) {
            pageSize.setData(OrikaUtil.convertList(bugPage.getRecords(), BugBO.class));
        }
        return pageSize;
    }

    @Override
    public boolean createBug(BugBO bugBO) {
        Bug bug = OrikaUtil.convert(bugBO, Bug.class);
        bug.setStatus(BugStatus.NOT_HANDLE.getType());
        bug.setCreateTime(System.currentTimeMillis());
        bug.setUpdateTime(System.currentTimeMillis());
        return save(bug);
    }

    @Override
    public boolean updateBug(BugBO bugBO) {
        Bug bug = OrikaUtil.convert(bugBO, Bug.class);
        bug.setUpdateTime(System.currentTimeMillis());
        return update(bug, Wrappers.lambdaUpdate(Bug.class).eq(Bug::getBugId, bug.getBugId()));
    }

    @Override
    public BugBO getBug(String bugId) {
        Bug bug = getOne(Wrappers.lambdaQuery(Bug.class).eq(Bug::getBugId, bugId));
        if (Objects.isNull(bug)) {
            return null;
        }
        return OrikaUtil.convert(bug, BugBO.class);
    }

    @Override
    public boolean deleteBug(String bugId) {
        return remove(Wrappers.lambdaQuery(Bug.class).eq(Bug::getBugId, bugId));
    }

    @Override
    public List<BugBO> getIterationBugs(String iterationId) {
        List<Bug> list = list(Wrappers.lambdaQuery(Bug.class).eq(Bug::getIterationId, iterationId));
        return OrikaUtil.convertList(list, BugBO.class);
    }

    @Override
    public List<BugBO> getBugsFuzzyByName(String queryName) {
        List<Bug> list = list(Wrappers.lambdaQuery(Bug.class).like(Bug::getBugName, queryName));
        return OrikaUtil.convertList(list, BugBO.class);
    }

    @Override
    public List<BugBO> getSpaceNotHandleBugs(String spaceId) {
        List<Bug> list = list(Wrappers.lambdaQuery(Bug.class).eq(Bug::getSpaceId, spaceId).in(Bug::getStatus,
                BugStatus.getNotHandleBugs().stream().map(BugStatus::getType).collect(Collectors.toList())));
        return OrikaUtil.convertList(list, BugBO.class);
    }

    @Override
    public List<BugBO> getSpaceUserNotHandleBugs(String spaceId, String userId) {
        List<Bug> list = list(Wrappers.lambdaQuery(Bug.class).eq(Bug::getSpaceId, spaceId)
                .eq(Bug::getAcceptor, userId)
                .in(Bug::getStatus, BugStatus.getNotHandleBugs().stream().map(BugStatus::getType)
                        .collect(Collectors.toList())));
        return OrikaUtil.convertList(list, BugBO.class);
    }

    @Override
    public List<BugBO> getIterationNotHandleBugs(String iterationId) {
        List<Bug> list = list(Wrappers.lambdaQuery(Bug.class).eq(Bug::getIterationId, iterationId).in(Bug::getStatus,
                BugStatus.getNotHandleBugs().stream().map(BugStatus::getType).collect(Collectors.toList())));
        return OrikaUtil.convertList(list, BugBO.class);
    }

    @Override
    public List<BugBO> getNotCompleteBugs(List<String> bugIds) {
        if (CollectionUtils.isEmpty(bugIds)) {
            return Collections.emptyList();
        }
        List<Bug> list = list(Wrappers.lambdaQuery(Bug.class).in(Bug::getBugId, bugIds).in(Bug::getStatus,
                BugStatus.getNotHandleBugs().stream().map(BugStatus::getType).collect(Collectors.toList())));
        return OrikaUtil.convertList(list, BugBO.class);
    }

    @Override
    public List<BugBO> getBugsByIds(List<String> bugIds) {
        if (CollectionUtils.isEmpty(bugIds)) {
            return Collections.emptyList();
        }
        List<Bug> list = list(Wrappers.lambdaQuery(Bug.class).in(Bug::getBugId, bugIds));
        return OrikaUtil.convertList(list, BugBO.class);
    }

    @Override
    public List<BugBO> getAllNotCompleteBugs() {
        List<Integer> notCompleteStatus = BugStatus.getNotHandleBugs().stream().map(BugStatus::getType)
                .collect(Collectors.toList());
        List<Bug> list = list(Wrappers.lambdaQuery(Bug.class).in(Bug::getStatus, notCompleteStatus));
        return OrikaUtil.convertList(list, BugBO.class);
    }

    @Override
    public boolean batchUpdateStatus(List<String> bugIds, int status) {
        if (CollectionUtils.isEmpty(bugIds)) {
            return false;
        }
        UpdateWrapper<Bug> updateWrapper = new UpdateWrapper<>();
        updateWrapper.set(BUG_STATUS_COLUM_NAME, status)
                .set(UPDATE_TIME_COLUMN_NAME, System.currentTimeMillis())
                .in(BUG_ID_COLUMN_NAME, bugIds);
        return baseMapper.update(null, updateWrapper) > 0;
    }

    @Override
    public boolean batchUpdateProcessing(List<String> notCompleteBugIds) {
        if (CollectionUtils.isEmpty(notCompleteBugIds)) {
            return false;
        }
        long currentTimeMillis = System.currentTimeMillis();
        UpdateWrapper<Bug> updateWrapper = new UpdateWrapper<>();
        updateWrapper.set(BUG_STATUS_COLUM_NAME, BugStatus.WORKING.getType())
                .set(START_TIME_COLUMN_NAME, currentTimeMillis)
                .set(UPDATE_TIME_COLUMN_NAME, currentTimeMillis)
                .in(BUG_ID_COLUMN_NAME, notCompleteBugIds)
                .eq(BUG_STATUS_COLUM_NAME, BugStatus.NOT_HANDLE.getType());
        return baseMapper.update(null, updateWrapper) > 0;
    }

    @Override
    public List<BugBO> getAllBugs() {
        List<Bug> list = list();
        return OrikaUtil.convertList(list, BugBO.class);
    }

    @Override
    public List<BugBO> queryWorkItems(WorkItemQueryBO query) {
        if (Objects.nonNull(query.getSpaceIds()) && query.getSpaceIds().isEmpty()) {
            return Collections.emptyList();
        }
        LambdaQueryWrapper<Bug> wrapper = Wrappers.lambdaQuery(Bug.class);
        if (StringUtils.isNotBlank(query.getSpaceId())) {
            wrapper.eq(Bug::getSpaceId, query.getSpaceId());
        }
        if (StringUtils.isNotBlank(query.getName())) {
            wrapper.like(Bug::getBugName, query.getName());
        }
        appendBaseFilters(query, wrapper);
        appendScopeFilter(query, wrapper);
        return OrikaUtil.convertList(list(wrapper), BugBO.class);
    }

    /**
     * 列表通用筛选：状态、优先级、时间区间、处理人；预计结束区间会自动排除未设置的条目
     */
    private void appendBaseFilters(WorkItemQueryBO query, LambdaQueryWrapper<Bug> wrapper) {
        if (CollectionUtils.isNotEmpty(query.getSpaceIds())) {
            wrapper.in(Bug::getSpaceId, query.getSpaceIds());
        }
        Optional.ofNullable(query.getStatus()).ifPresent(status -> wrapper.eq(Bug::getStatus, status));
        Optional.ofNullable(query.getLevel()).ifPresent(level -> wrapper.eq(Bug::getLevel, level));
        Optional.ofNullable(query.getCreateTimeStart()).ifPresent(start -> wrapper.ge(Bug::getCreateTime, start));
        Optional.ofNullable(query.getCreateTimeEnd()).ifPresent(end -> wrapper.le(Bug::getCreateTime, end));
        if (Objects.nonNull(query.getExpectTimeStart()) || Objects.nonNull(query.getExpectTimeEnd())) {
            wrapper.isNotNull(Bug::getExpectTime).gt(Bug::getExpectTime, 0L);
            Optional.ofNullable(query.getExpectTimeStart())
                    .ifPresent(start -> wrapper.ge(Bug::getExpectTime, start));
            Optional.ofNullable(query.getExpectTimeEnd())
                    .ifPresent(end -> wrapper.le(Bug::getExpectTime, end));
        }
    }

    /**
     * 数据范围：todo/done 的用户维度锁定为当前登录用户，不接受前端传其他处理人
     */
    private void appendScopeFilter(WorkItemQueryBO query, LambdaQueryWrapper<Bug> wrapper) {
        WorkItemScope scope = Optional.ofNullable(query.getScope()).orElse(WorkItemScope.ALL);
        if (WorkItemScope.TODO == scope || WorkItemScope.DONE == scope) {
            List<Integer> notHandleStatus = BugStatus.getNotHandleBugs().stream().map(BugStatus::getType)
                    .collect(Collectors.toList());
            wrapper.eq(Bug::getAcceptor, query.getCurrentUserId());
            if (WorkItemScope.TODO == scope) {
                wrapper.in(Bug::getStatus, notHandleStatus);
            } else {
                wrapper.notIn(Bug::getStatus, notHandleStatus);
            }
            return;
        }
        if (WorkItemScope.CREATED == scope) {
            wrapper.eq(Bug::getProposer, query.getCurrentUserId());
        }
        if (StringUtils.isNotBlank(query.getAcceptor())) {
            wrapper.eq(Bug::getAcceptor, query.getAcceptor());
        }
    }
}
