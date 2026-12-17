package com.zj.demand.service;

import com.zj.contract.interaction.auth.IAuthService;
import com.zj.common.id.UniqueIdService;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.common.utils.OrikaUtil;
import com.zj.demand.entity.IterationDto;
import com.zj.demand.entity.IterationMemberDto;
import com.zj.demand.entity.IterationStatisticDto;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.entity.bo.demand.BugBO;
import com.zj.domain.entity.bo.demand.BusinessStatusBO;
import com.zj.domain.entity.bo.demand.DemandBO;
import com.zj.domain.entity.bo.demand.IterationBO;
import com.zj.domain.entity.bo.service.ResourceMemberBO;
import com.zj.domain.entity.enums.BusinessStatusType;
import com.zj.domain.entity.enums.IterationStatus;
import com.zj.domain.entity.enums.MemberType;
import com.zj.domain.entity.enums.StatusAction;
import com.zj.domain.repository.demand.*;
import com.zj.domain.service.demand.BusinessStatusDomainService;
import com.zj.domain.service.demand.StatusTransitionDomainService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
public class IterationService {

    private final IDemandQueryRepository demandRepository;
    private final IBugQueryRepository bugRepository;
    private final IterationCommandRepository iterationRepository;
    private final UniqueIdService uniqueIdService;
    private final IAuthService authService;
    private final IMemberCommandRepository memberRepository;
    private final IBusinessStatusQueryRepository businessStatusRepository;
    private final ICommentCommandRepository commentRepository;
    private final BusinessStatusDomainService businessStatusDomainService;
    private final StatusTransitionDomainService statusTransitionDomainService;
    private final SpaceAccessService spaceAccessService;

    public IterationService(IDemandQueryRepository demandRepository, IBugQueryRepository bugRepository,
                            IterationCommandRepository iterationRepository,
                            UniqueIdService uniqueIdService, IAuthService authService,
                            IMemberCommandRepository memberRepository, IBusinessStatusQueryRepository businessStatusRepository,
                            ICommentCommandRepository commentRepository,
                            BusinessStatusDomainService businessStatusDomainService,
                            StatusTransitionDomainService statusTransitionDomainService,
                            SpaceAccessService spaceAccessService) {
        this.demandRepository = demandRepository;
        this.bugRepository = bugRepository;
        this.iterationRepository = iterationRepository;
        this.uniqueIdService = uniqueIdService;
        this.authService = authService;
        this.memberRepository = memberRepository;
        this.businessStatusRepository = businessStatusRepository;
        this.commentRepository = commentRepository;
        this.businessStatusDomainService = businessStatusDomainService;
        this.statusTransitionDomainService = statusTransitionDomainService;
        this.spaceAccessService = spaceAccessService;
    }

    public List<IterationBO> getSpaceIterationList(String spaceId) {
        spaceAccessService.assertMember(spaceId);
        String currentUserId = authService.getCurrentUserId();
        List<ResourceMemberBO> resourceMembers = memberRepository.getByRelationMember(currentUserId,
                MemberType.ITERATION_MEMBER.getType());
        if (CollectionUtils.isEmpty(resourceMembers)) {
            return Collections.emptyList();
        }
        List<String> iterationIds =
                resourceMembers.stream().map(ResourceMemberBO::getResourceId).collect(Collectors.toList());
        return iterationRepository.getIterationList(spaceId, iterationIds);
    }

    @Transactional
    public IterationBO createIteration(IterationDto iterationDto) {
        if (StringUtils.isBlank(iterationDto.getSpaceId())) {
            log.info("create iteration spaceId is blank");
            throw new ApiException(ErrorCode.PARAM_VALIDATE_ERROR);
        }
        spaceAccessService.assertMember(iterationDto.getSpaceId());
        IterationBO iterationBO = OrikaUtil.convert(iterationDto, IterationBO.class);
        iterationBO.setIterationId(uniqueIdService.getUniqueId());
        String currentUserId = authService.getCurrentUserId();
        iterationBO.setUserId(currentUserId);
        IterationBO iteration = iterationRepository.createIteration(iterationBO);
        if (Objects.nonNull(iteration)) {
            ResourceMemberBO resourceMemberBO = new ResourceMemberBO();
            resourceMemberBO.setMemberType(MemberType.ITERATION_MEMBER.getType());
            resourceMemberBO.setRelationId(currentUserId);
            resourceMemberBO.setResourceId(iteration.getIterationId());
            boolean addResourceMember = memberRepository.addResourceMember(resourceMemberBO);
            log.info("add default iteration member result={}", addResourceMember);
        }
        return iteration;
    }

    @Transactional
    public Boolean updateIteration(String iterationId, IterationDto iterationDto) {
        IterationBO iteration = OrikaUtil.convert(iterationDto, IterationBO.class);
        IterationBO current = iterationRepository.getIteration(iterationId);
        if (Objects.isNull(current)) {
            log.info("iteration is not exist={}", iterationId);
            throw new ApiException(ErrorCode.ITERATION_NOT_EXIST);
        }
        spaceAccessService.assertMember(current.getSpaceId());
        if (StringUtils.isNotBlank(iteration.getSpaceId())
                && !Objects.equals(iteration.getSpaceId(), current.getSpaceId())) {
            spaceAccessService.assertMember(iteration.getSpaceId());
        }
        businessStatusDomainService.checkEditable(BusinessStatusType.ITERATION, current.getStatus());
        if (Objects.nonNull(iteration.getStatus())
                && !Objects.equals(iteration.getStatus(), current.getStatus())) {
            statusTransitionDomainService.assertCanTransit(BusinessStatusType.ITERATION, current.getStatus(),
                    iteration.getStatus(), StatusAction.USER_UPDATE);
            if (Objects.equals(iteration.getStatus(), IterationStatus.COMPLETE.getType())) {
                assertWorkItemsTerminal(iterationId);
            }
        }
        return iterationRepository.updateIteration(iteration);
    }

    /**
     * 迭代切换为已完成前，校验关联的需求与缺陷是否全部进入终态
     */
    private void assertWorkItemsTerminal(String iterationId) {
        List<DemandBO> unfinishedDemands = demandRepository.getIterationDemand(iterationId).stream()
                .filter(demand -> !businessStatusDomainService.isUnchangeable(BusinessStatusType.DEMAND,
                        demand.getStatus()))
                .collect(Collectors.toList());
        List<BugBO> unfinishedBugs = bugRepository.getIterationBugs(iterationId).stream()
                .filter(bug -> !businessStatusDomainService.isUnchangeable(BusinessStatusType.BUG, bug.getStatus()))
                .collect(Collectors.toList());
        if (CollectionUtils.isEmpty(unfinishedDemands) && CollectionUtils.isEmpty(unfinishedBugs)) {
            return;
        }
        log.info("iteration has unfinished work items, iterationId={}, demandCount={}, bugCount={}",
                iterationId, unfinishedDemands.size(), unfinishedBugs.size());
        throw new ApiException(ErrorCode.ITERATION_HAS_UNFINISHED_WORK_ITEM,
                buildUnfinishedWorkItemMessage(unfinishedDemands.size(), unfinishedBugs.size()));
    }

    private String buildUnfinishedWorkItemMessage(int demandCount, int bugCount) {
        List<String> parts = new ArrayList<>();
        if (demandCount > 0) {
            parts.add(demandCount + " 个需求");
        }
        if (bugCount > 0) {
            parts.add(bugCount + " 个缺陷");
        }
        return String.join("、", parts);
    }

    /**
     * 需求 / 缺陷开始后，自动把未开始的迭代推进为进行中；已取消 / 已完成保持不变
     */
    public void autoStartIteration(BusinessStatusType workItemType, Integer workItemStatus, String iterationId) {
        if (StringUtils.isBlank(iterationId)
                || !statusTransitionDomainService.isWorkItemStarted(workItemType, workItemStatus)) {
            return;
        }
        IterationBO iteration = iterationRepository.getIteration(iterationId);
        if (Objects.isNull(iteration) || !Objects.equals(iteration.getStatus(),
                IterationStatus.NOT_HANDLE.getType())) {
            return;
        }
        statusTransitionDomainService.assertCanTransit(BusinessStatusType.ITERATION, iteration.getStatus(),
                IterationStatus.WORKING.getType(), StatusAction.AUTO_START);
        boolean updated = iterationRepository.updateIterationStatusIfMatch(iterationId,
                IterationStatus.NOT_HANDLE.getType(), IterationStatus.WORKING.getType());
        log.info("auto start iteration by work item, iterationId={}, workItemType={}, updated={}",
                iterationId, workItemType, updated);
    }

    public void autoStartIterations(BusinessStatusType workItemType, Integer workItemStatus,
                                    Collection<String> iterationIds) {
        if (CollectionUtils.isEmpty(iterationIds)
                || !statusTransitionDomainService.isWorkItemStarted(workItemType, workItemStatus)) {
            return;
        }
        iterationIds.stream().filter(StringUtils::isNotBlank).distinct()
                .forEach(iterationId -> autoStartIteration(workItemType, workItemStatus, iterationId));
    }

    @Transactional
    public boolean deleteIteration(String iterationId) {
        IterationBO current = iterationRepository.getIteration(iterationId);
        if (Objects.isNull(current)) {
            log.info("iteration is not exist={}", iterationId);
            throw new ApiException(ErrorCode.ITERATION_NOT_EXIST);
        }
        spaceAccessService.assertMember(current.getSpaceId());
        List<BugBO> notHandleBugs = bugRepository.getIterationNotHandleBugs(iterationId);
        if (CollectionUtils.isNotEmpty(notHandleBugs)) {
            log.info("iteration has bugs can not delete iteration={}", iterationId);
            throw new ApiException(ErrorCode.ITERATION_HAS_NOT_COMPLETE_BUG);
        }
        List<DemandBO> notHandleDemands = demandRepository.getIterationNotHandleDemands(iterationId);
        if (CollectionUtils.isNotEmpty(notHandleDemands)) {
            log.info("iteration has demands can not delete iteration={}", iterationId);
            throw new ApiException(ErrorCode.ITERATION_HAS_NOT_COMPLETE_DEMAND);
        }
        boolean deleteResult = iterationRepository.deleteIteration(iterationId);
        if (!deleteResult) {
            log.info("delete iteration failed, skip member and comment clean iterationId={}", iterationId);
            return false;
        }
        boolean deleteIterationUsers = memberRepository.deleteResourceMemberByType(iterationId,
                MemberType.ITERATION_MEMBER);
        log.info("delete iteration users result={}", deleteIterationUsers);

        boolean deleteComments = commentRepository.deleteByRelativeId(iterationId);
        log.info("delete iteration comments result={}", deleteComments);
        return true;
    }

    public IterationBO getIteration(String iterationId) {
        IterationBO iteration = iterationRepository.getIteration(iterationId);
        if (Objects.isNull(iteration)) {
            log.info("iteration is not exist={}", iterationId);
            throw new ApiException(ErrorCode.ITERATION_NOT_EXIST);
        }
        spaceAccessService.assertMember(iteration.getSpaceId());
        return iteration;
    }

    public IterationStatisticDto getIterationStatistic(String iterationId) {
        getIteration(iterationId);
        List<DemandBO> iterationDemand = demandRepository.getIterationDemand(iterationId);
        double demandWorkload = iterationDemand.stream().filter(Objects::nonNull)
                .mapToInt(demand -> Optional.ofNullable(demand.getWorkload()).orElse(0)).sum();
        List<BugBO> iterationBugs = bugRepository.getIterationBugs(iterationId);
        double bugWorkload = iterationBugs.stream().filter(Objects::nonNull)
                .mapToDouble(bug -> Optional.ofNullable(bug.getWorkload()).orElse(0)).sum();
        return new IterationStatisticDto(iterationDemand.size(), iterationBugs.size(), 0,
                (int) (demandWorkload + bugWorkload));
    }

    public List<UserBO> queryIterationMembers(String iterationId) {
        getIteration(iterationId);
        return memberRepository.getResourceUserMembers(iterationId, MemberType.ITERATION_MEMBER.getType());
    }

    public Boolean addIterationMember(IterationMemberDto memberDto) {
        IterationBO iteration = getIteration(memberDto.getIterationId());
        if (!spaceAccessService.isMember(iteration.getSpaceId(), memberDto.getUserId())) {
            log.info("add iteration member rejected, user is not space member, iterationId={}, userId={}",
                    memberDto.getIterationId(), memberDto.getUserId());
            throw new ApiException(ErrorCode.ITERATION_MEMBER_NOT_SPACE_MEMBER);
        }
        ResourceMemberBO resourceMemberBO = new ResourceMemberBO();
        resourceMemberBO.setMemberType(MemberType.ITERATION_MEMBER.getType());
        resourceMemberBO.setResourceId(memberDto.getIterationId());
        resourceMemberBO.setRelationId(memberDto.getUserId());
        return memberRepository.addResourceMember(resourceMemberBO);
    }

    public Boolean deleteIterationMember(String iterationId, String userId) {
        IterationBO iteration = getIteration(iterationId);
        if (Objects.equals(iteration.getUserId(), userId)) {
            log.info("iteration creator can not be removed, iterationId={}, userId={}", iterationId, userId);
            throw new ApiException(ErrorCode.ITERATION_CREATOR_CANNOT_REMOVE);
        }
        return memberRepository.deleteResourceMember(iterationId, userId, MemberType.ITERATION_MEMBER);
    }

    public List<BusinessStatusBO> getIterationStatuses() {
        return businessStatusRepository.getIterationStatuses();
    }

    public void checkIterationUnchangeable(String iterationId) {
        if (StringUtils.isBlank(iterationId)) {
            return;
        }
        IterationBO iteration = iterationRepository.getIteration(iterationId);
        if (Objects.nonNull(iteration) && businessStatusDomainService.isUnchangeable(
                BusinessStatusType.ITERATION, iteration.getStatus())) {
            log.info("iteration is complete can not create bug or demand = {}", iterationId);
            throw new ApiException(ErrorCode.ITERATION_IS_UNCHANGEABLE);
        }
    }
}
