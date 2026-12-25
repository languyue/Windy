package com.zj.demand.service;

import com.zj.contract.event.CodeChangePublishedEvent;
import com.zj.contract.event.CodePushedEvent;
import com.zj.contract.interaction.codechange.CodeChangeView;
import com.zj.contract.interaction.codechange.ICodeChangeReader;
import com.zj.domain.entity.bo.demand.BugBO;
import com.zj.domain.entity.bo.demand.DemandBO;
import com.zj.domain.entity.bo.demand.WorkTaskBO;
import com.zj.domain.entity.enums.BugStatus;
import com.zj.domain.entity.enums.BusinessStatusType;
import com.zj.domain.entity.enums.DemandStatus;
import com.zj.domain.entity.enums.RelationType;
import com.zj.domain.entity.enums.StatusAction;
import com.zj.domain.entity.enums.WorkTaskStatus;
import com.zj.domain.repository.demand.IBugCommandRepository;
import com.zj.domain.repository.demand.IDemandCommandRepository;
import com.zj.domain.repository.demand.IWorkTaskCommandRepository;
import com.zj.domain.service.demand.StatusTransitionDomainService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 发布事件应用服务：承接流水线域事件，编排跨上下文分支判断与本域资源状态推进，
 * 状态规则由领域服务校验。
 *
 * @author guyuelan
 */
@Slf4j
@Service
public class PublishEndService {

    private final ICodeChangeReader codeChangeReader;
    private final IDemandCommandRepository demandRepository;
    private final IBugCommandRepository bugRepository;
    private final IWorkTaskCommandRepository workTaskRepository;
    private final StatusTransitionDomainService statusTransitionDomainService;
    private final IterationService iterationService;

    public PublishEndService(ICodeChangeReader codeChangeReader,
                             IDemandCommandRepository demandRepository,
                             IBugCommandRepository bugRepository,
                             IWorkTaskCommandRepository workTaskRepository,
                             StatusTransitionDomainService statusTransitionDomainService,
                             IterationService iterationService) {
        this.codeChangeReader = codeChangeReader;
        this.demandRepository = demandRepository;
        this.bugRepository = bugRepository;
        this.workTaskRepository = workTaskRepository;
        this.statusTransitionDomainService = statusTransitionDomainService;
        this.iterationService = iterationService;
    }

    /**
     * 监听流水线域发出的"代码已推送"事件，把关联的需求与缺陷推进到研发中。
     *
     * @param event 代码推送事件
     */
    @EventListener
    @Transactional
    public void onCodePushed(CodePushedEvent event) {
        log.info("receive code pushed event serviceId={}", event.getServiceId());
        Map<Integer, List<String>> relationMap = event.getRelationMap();
        if (Objects.isNull(relationMap) || relationMap.isEmpty()) {
            return;
        }
        pushDemands(relationMap.get(RelationType.DEMAND.getType()));
        pushBugs(relationMap.get(RelationType.BUG.getType()));
    }

    /**
     * 监听流水线域发出的"代码变更已发布"事件，推进本域资源状态。
     *
     * @param event 发布完成事件
     */
    @EventListener
    @Transactional
    public void onCodeChangePublished(CodeChangePublishedEvent event) {
        log.info("receive code change published event serviceId={}", event.getServiceId());
        Map<Integer, List<String>> relationMap = event.getRelationMap();
        if (Objects.isNull(relationMap) || relationMap.isEmpty()) {
            log.info("no relation source to finish");
            return;
        }
        finishDemands(relationMap.get(RelationType.DEMAND.getType()), event.getPublishBranches());
        finishBugs(relationMap.get(RelationType.BUG.getType()), event.getPublishBranches());
        completeWorkTasks(relationMap.get(RelationType.WORK.getType()));
    }

    private void pushDemands(List<String> demandIds) {
        if (CollectionUtils.isEmpty(demandIds)) {
            return;
        }
        List<DemandBO> pushedDemands = demandRepository.getDemandsByIds(demandIds).stream()
                .filter(demand -> Objects.equals(demand.getStatus(), DemandStatus.NOT_HANDLE.getType()))
                .collect(Collectors.toList());
        statusTransitionDomainService.assertCanTransit(BusinessStatusType.DEMAND,
                DemandStatus.NOT_HANDLE.getType(), DemandStatus.WORKING.getType(), StatusAction.SYSTEM_PUSH);
        boolean updated = demandRepository.batchUpdateProcessing(demandIds);
        log.info("system push demand processing result={} ids={}", updated, demandIds);
        if (updated) {
            iterationService.autoStartIterations(BusinessStatusType.DEMAND, DemandStatus.WORKING.getType(),
                    pushedDemands.stream().map(DemandBO::getIterationId).collect(Collectors.toList()));
        }
    }

    private void pushBugs(List<String> bugIds) {
        if (CollectionUtils.isEmpty(bugIds)) {
            return;
        }
        List<BugBO> pushedBugs = bugRepository.getBugsByIds(bugIds).stream()
                .filter(bug -> Objects.equals(bug.getStatus(), BugStatus.NOT_HANDLE.getType()))
                .collect(Collectors.toList());
        statusTransitionDomainService.assertCanTransit(BusinessStatusType.BUG,
                BugStatus.NOT_HANDLE.getType(), BugStatus.WORKING.getType(), StatusAction.SYSTEM_PUSH);
        boolean updated = bugRepository.batchUpdateProcessing(bugIds);
        log.info("system push bug processing result={} ids={}", updated, bugIds);
        if (updated) {
            iterationService.autoStartIterations(BusinessStatusType.BUG, BugStatus.WORKING.getType(),
                    pushedBugs.stream().map(BugBO::getIterationId).collect(Collectors.toList()));
        }
    }

    private void finishDemands(List<String> demandIds, List<String> publishBranches) {
        if (CollectionUtils.isEmpty(demandIds)) {
            return;
        }
        Map<Boolean, List<String>> partitionMap = partitionByAllBranchPublish(demandIds, RelationType.DEMAND,
                publishBranches);
        publishDemands(partitionMap.get(true));
        pushDemands(partitionMap.get(false));
    }

    private void finishBugs(List<String> bugIds, List<String> publishBranches) {
        if (CollectionUtils.isEmpty(bugIds)) {
            return;
        }
        Map<Boolean, List<String>> partitionMap = partitionByAllBranchPublish(bugIds, RelationType.BUG,
                publishBranches);
        publishBugs(partitionMap.get(true));
        pushBugs(partitionMap.get(false));
    }

    private void publishDemands(List<String> demandIds) {
        if (CollectionUtils.isEmpty(demandIds)) {
            return;
        }
        List<DemandBO> publishableDemands = demandRepository.getNotCompleteDemandByIds(demandIds);
        publishableDemands.forEach(demand -> statusTransitionDomainService.assertCanTransit(
                BusinessStatusType.DEMAND, demand.getStatus(), DemandStatus.PUBLISHED.getType(),
                StatusAction.SYSTEM_PUBLISH));
        List<String> publishIds = publishableDemands.stream().map(DemandBO::getDemandId)
                .collect(Collectors.toList());
        boolean updated = demandRepository.batchUpdateStatus(publishIds, DemandStatus.PUBLISHED.getType());
        log.info("system publish demand result={} ids={}", updated, publishIds);
        if (updated) {
            iterationService.autoStartIterations(BusinessStatusType.DEMAND, DemandStatus.PUBLISHED.getType(),
                    publishableDemands.stream().map(DemandBO::getIterationId).collect(Collectors.toList()));
        }
    }

    private void publishBugs(List<String> bugIds) {
        if (CollectionUtils.isEmpty(bugIds)) {
            return;
        }
        List<BugBO> publishableBugs = bugRepository.getNotCompleteBugs(bugIds);
        publishableBugs.forEach(bug -> statusTransitionDomainService.assertCanTransit(
                BusinessStatusType.BUG, bug.getStatus(), BugStatus.PUBLISHED.getType(),
                StatusAction.SYSTEM_PUBLISH));
        List<String> publishIds = publishableBugs.stream().map(BugBO::getBugId)
                .collect(Collectors.toList());
        boolean updated = bugRepository.batchUpdateStatus(publishIds, BugStatus.PUBLISHED.getType());
        log.info("system publish bug result={} ids={}", updated, publishIds);
        if (updated) {
            iterationService.autoStartIterations(BusinessStatusType.BUG, BugStatus.PUBLISHED.getType(),
                    publishableBugs.stream().map(BugBO::getIterationId).collect(Collectors.toList()));
        }
    }

    private void completeWorkTasks(List<String> taskIds) {
        if (CollectionUtils.isEmpty(taskIds)) {
            return;
        }
        List<WorkTaskBO> notCompleteTasks = workTaskRepository.getNotCompleteWorkTasks(taskIds);
        notCompleteTasks.forEach(task -> statusTransitionDomainService.assertCanTransit(
                BusinessStatusType.WORK, task.getStatus(), WorkTaskStatus.COMPLETE.getType(),
                StatusAction.SYSTEM_PUBLISH));
        List<String> completeIds = notCompleteTasks.stream().map(WorkTaskBO::getTaskId)
                .collect(Collectors.toList());
        boolean updated = workTaskRepository.batchUpdateStatus(completeIds, WorkTaskStatus.COMPLETE.getType());
        log.info("system publish complete work task result={} ids={}", updated, completeIds);
    }

    private Map<Boolean, List<String>> partitionByAllBranchPublish(List<String> relationIds,
                                                                   RelationType relationType,
                                                                   List<String> publishBranches) {
        return relationIds.stream().collect(Collectors.partitioningBy(relationId ->
                isAllBranchPublish(relationId, relationType, publishBranches)));
    }

    private boolean isAllBranchPublish(String relationId, RelationType relationType, List<String> branches) {
        List<CodeChangeView> codeChanges = codeChangeReader.listByRelation(relationId, relationType.getType());
        return codeChanges.stream().allMatch(codeChange -> branches.contains(codeChange.getChangeBranch()));
    }
}
