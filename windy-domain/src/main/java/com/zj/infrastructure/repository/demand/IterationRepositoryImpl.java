package com.zj.infrastructure.repository.demand;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.demand.IterationBO;
import com.zj.domain.entity.bo.service.ResourceMemberBO;
import com.zj.domain.entity.enums.IterationStatus;
import com.zj.domain.entity.enums.MemberType;
import com.zj.infrastructure.entity.po.demand.Iteration;
import com.zj.infrastructure.mapper.demand.IterationMapper;
import com.zj.domain.repository.demand.IMemberCommandRepository;
import com.zj.domain.repository.demand.IterationCommandRepository;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Repository;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

@Repository
public class IterationRepositoryImpl extends ServiceImpl<IterationMapper, Iteration> implements IterationCommandRepository {

    private final IMemberCommandRepository memberRepository;

    public IterationRepositoryImpl(IMemberCommandRepository memberRepository) {
        this.memberRepository = memberRepository;
    }

    @Override
    public List<IterationBO> getIterationList(String spaceId, List<String> iterationIds) {
        if (CollectionUtils.isEmpty(iterationIds)) {
            return Collections.emptyList();
        }
        List<Iteration> iterations = list(Wrappers.lambdaQuery(Iteration.class).in(Iteration::getIterationId,
                        iterationIds)
                .eq(Iteration::getSpaceId, spaceId).orderByDesc(Iteration::getCreateTime));
        return OrikaUtil.convertList(iterations, IterationBO.class);
    }

    @Override
    public List<IterationBO> getSpaceNotHandleIterations(String spaceId) {
        List<Iteration> iterations = list(Wrappers.lambdaQuery(Iteration.class).eq(Iteration::getSpaceId, spaceId)
                .in(Iteration::getStatus, IterationStatus.getNotHandleIterations().stream().map(IterationStatus::getType)
                        .collect(Collectors.toList())));
        return OrikaUtil.convertList(iterations, IterationBO.class);
    }

    @Override
    public IterationBO createIteration(IterationBO iterationBO) {
        iterationBO.setCreateTime(System.currentTimeMillis());
        iterationBO.setUpdateTime(System.currentTimeMillis());
        Iteration iteration = OrikaUtil.convert(iterationBO, Iteration.class);
        boolean result = save(iteration);
        if (result) {
            ResourceMemberBO resourceMemberBO = new ResourceMemberBO();
            resourceMemberBO.setRelationId(iterationBO.getUserId());
            resourceMemberBO.setMemberType(MemberType.ITERATION_MEMBER.getType());
            resourceMemberBO.setResourceId(iterationBO.getIterationId());
            memberRepository.addResourceMember(resourceMemberBO);
        }
        return result ? iterationBO : null;
    }

    @Override
    public IterationBO getIteration(String iterationId) {
        Iteration iteration = getOne(Wrappers.lambdaQuery(Iteration.class).eq(Iteration::getIterationId, iterationId));
        if (Objects.isNull(iteration)) {
            return null;
        }
        return OrikaUtil.convert(iteration, IterationBO.class);
    }

    @Override
    public List<IterationBO> getIterationsByIds(List<String> iterationIds) {
        if (CollectionUtils.isEmpty(iterationIds)) {
            return Collections.emptyList();
        }
        List<Iteration> iterations = list(Wrappers.lambdaQuery(Iteration.class)
                .in(Iteration::getIterationId, iterationIds));
        return OrikaUtil.convertList(iterations, IterationBO.class);
    }

    @Override
    public boolean deleteIteration(String iterationId) {
        return remove(Wrappers.lambdaQuery(Iteration.class).eq(Iteration::getIterationId, iterationId));
    }

    @Override
    public boolean updateIteration(IterationBO iterationBO) {
        iterationBO.setUpdateTime(System.currentTimeMillis());
        Iteration iteration = OrikaUtil.convert(iterationBO, Iteration.class);
        return update(iteration, Wrappers.lambdaQuery(Iteration.class).eq(Iteration::getIterationId,
                iteration.getIterationId()));
    }

    @Override
    public boolean updateIterationStatusIfMatch(String iterationId, Integer currentStatus, Integer targetStatus) {
        LambdaUpdateWrapper<Iteration> wrapper = Wrappers.lambdaUpdate(Iteration.class)
                .set(Iteration::getStatus, targetStatus)
                .set(Iteration::getUpdateTime, System.currentTimeMillis())
                .eq(Iteration::getIterationId, iterationId)
                .eq(Iteration::getStatus, currentStatus);
        return baseMapper.update(null, wrapper) > 0;
    }
}
