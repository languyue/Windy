package com.zj.pipeline.service;

import com.zj.contract.event.CodeChangePublishedEvent;
import com.zj.contract.event.PipelineFinishedEvent;
import com.zj.domain.entity.bo.pipeline.CodeChangeBO;
import com.zj.domain.entity.bo.pipeline.PipelineArtifactBO;
import com.zj.domain.entity.bo.pipeline.PipelineBO;
import com.zj.domain.entity.bo.pipeline.PipelineHistoryBO;
import com.zj.domain.entity.bo.pipeline.PublishBindBO;
import com.zj.domain.entity.enums.DeployStatus;
import com.zj.domain.repository.pipeline.ICodeChangeCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineArtifactQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineDeploymentQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineHistoryQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineQueryRepository;
import com.zj.domain.repository.pipeline.IPublishBindCommandRepository;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 发布结束后的业务域收尾。
 *
 * 这段逻辑原先在 master 的 PublishEndListener 里，跨进程直接写业务域与发布绑定表；
 * 现在 master 只发事件，收尾由业务域自己完成。
 *
 * @author guyuelan
 */
@Slf4j
@Service
public class PipelineFinishService {

    private final IPublishBindCommandRepository publishBindRepository;
    private final ICodeChangeCommandRepository codeChangeRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final IPipelineQueryRepository pipelineRepository;
    private final IPipelineHistoryQueryRepository pipelineHistoryRepository;
    private final IPipelineArtifactQueryRepository artifactRepository;
    private final IPipelineDeploymentQueryRepository deploymentRepository;

    public PipelineFinishService(IPublishBindCommandRepository publishBindRepository,
        ICodeChangeCommandRepository codeChangeRepository,
        ApplicationEventPublisher eventPublisher,
        IPipelineQueryRepository pipelineRepository,
        IPipelineHistoryQueryRepository pipelineHistoryRepository,
        IPipelineArtifactQueryRepository artifactRepository,
        IPipelineDeploymentQueryRepository deploymentRepository) {
        this.publishBindRepository = publishBindRepository;
        this.codeChangeRepository = codeChangeRepository;
        this.eventPublisher = eventPublisher;
        this.pipelineRepository = pipelineRepository;
        this.pipelineHistoryRepository = pipelineHistoryRepository;
        this.artifactRepository = artifactRepository;
        this.deploymentRepository = deploymentRepository;
    }

    /**
     * 处理 master 宣告的发布结束事件
     *
     * @param event 结束事件
     * @return 是否处理完成
     */
    public boolean handlePublishFinished(PipelineFinishedEvent event) {
        if (Objects.isNull(event)) {
            log.info("pipeline finished event is null, ignore");
            return false;
        }
        PipelineBO pipeline = pipelineRepository.getPipeline(event.getPipelineId());
        if (Objects.nonNull(pipeline) && Objects.equals(pipeline.getStage(), PipelineBO.STAGE_PROD)) {
            return handleProdDeployFinished(event);
        }
        if (Objects.isNull(event.getServiceId())) {
            log.info("pipeline finished event has no serviceId, ignore");
            return false;
        }

        //获取流水线所有的发布分支
        List<PublishBindBO> pipelinePublishes = publishBindRepository.getServicePublishes(event.getServiceId());
        List<String> branches =
                pipelinePublishes.stream().map(PublishBindBO::getBranch).collect(Collectors.toList());
        log.info("get publish branches ={}", branches);

        //根据发布分支查询的变更列表，然后更新需求或缺陷状态
        List<CodeChangeBO> serviceChangeList = codeChangeRepository.getServiceChanges(event.getServiceId());
        finishCodeRelatedResource(serviceChangeList, branches);

        //删除已发布的变更列表
        List<String> serviceChanges = serviceChangeList.stream()
                .filter(codeChange -> branches.contains(codeChange.getChangeBranch()))
                .map(CodeChangeBO::getChangeId).collect(Collectors.toList());
        log.info("code changes id ={}", serviceChanges);
        boolean batchDeleteCodeChange = codeChangeRepository.batchDeleteCodeChange(serviceChanges);

        //删除发布绑定的分支
        boolean deletePublishLine = publishBindRepository.deleteServicePublishes(event.getServiceId());
        log.info("delete code change result = {} delete publish result={}", batchDeleteCodeChange, deletePublishLine);
        return true;
    }

    private void finishCodeRelatedResource(List<CodeChangeBO> serviceChangeList, List<String> publishBranches) {
        if (CollectionUtils.isEmpty(serviceChangeList)) {
            log.info("service code change is empty not finish relation source");
            return;
        }

        //获取已发布的分支关联的变更，按关联类型分组后发事件，由业务域自己推进状态
        Map<Integer, List<String>> relationMap = serviceChangeList.stream()
                .filter(codeChange -> publishBranches.contains(codeChange.getChangeBranch()))
                .collect(Collectors.groupingBy(CodeChangeBO::getRelationType,
                        Collectors.mapping(CodeChangeBO::getRelationId, Collectors.toList())));
        CodeChangePublishedEvent publishedEvent = new CodeChangePublishedEvent();
        publishedEvent.setRelationMap(relationMap);
        publishedEvent.setPublishBranches(publishBranches);
        eventPublisher.publishEvent(publishedEvent);
    }

    /**
     * 生产阶段部署成功后，按制品快照里的变更关联推进需求/缺陷状态
     */
    private boolean handleProdDeployFinished(PipelineFinishedEvent event) {
        PipelineHistoryBO history = pipelineHistoryRepository.getPipelineHistory(event.getHistoryId());
        if (Objects.isNull(history) || StringUtils.isBlank(history.getArtifactId())) {
            log.info("prod deploy history has no artifact, skip finish event historyId={}",
                event.getHistoryId());
            return false;
        }
        boolean deployed = deploymentRepository.getDeploymentsByHistoryId(event.getHistoryId()).stream()
            .anyMatch(item -> Objects.equals(item.getStatus(), DeployStatus.DEPLOYED.getType()));
        if (!deployed) {
            log.info("prod deploy not success, skip finish event historyId={}", event.getHistoryId());
            return false;
        }
        PipelineArtifactBO artifact = artifactRepository.getArtifact(history.getArtifactId());
        if (Objects.isNull(artifact) || StringUtils.isBlank(artifact.getRelationId())
            || StringUtils.isBlank(artifact.getRelationType())) {
            log.info("artifact has no relation snapshot, skip historyId={} artifactId={}",
                event.getHistoryId(), history.getArtifactId());
            return true;
        }
        Integer relationType;
        try {
            relationType = Integer.valueOf(artifact.getRelationType().trim());
        } catch (NumberFormatException e) {
            log.warn("invalid relation type snapshot={} artifactId={}", artifact.getRelationType(),
                artifact.getArtifactId());
            return true;
        }
        String serviceId = StringUtils.defaultIfBlank(event.getServiceId(), history.getServiceId());
        List<String> branches = new ArrayList<>();
        List<CodeChangeBO> changes = codeChangeRepository.getCodeChangeByRelationId(
            artifact.getRelationId(), relationType);
        changes.forEach(change -> {
            if (StringUtils.isNotBlank(change.getChangeBranch())
                && !branches.contains(change.getChangeBranch())) {
                branches.add(change.getChangeBranch());
            }
        });
        if (StringUtils.isNotBlank(artifact.getBranch()) && !branches.contains(artifact.getBranch())) {
            branches.add(artifact.getBranch());
        }
        Map<Integer, List<String>> relationMap = new HashMap<>();
        relationMap.put(relationType, Collections.singletonList(artifact.getRelationId()));
        CodeChangePublishedEvent publishedEvent = new CodeChangePublishedEvent();
        publishedEvent.setServiceId(serviceId);
        publishedEvent.setRelationMap(relationMap);
        publishedEvent.setPublishBranches(branches);
        eventPublisher.publishEvent(publishedEvent);
        log.info("prod deploy finished, publish code change event serviceId={} relationType={} relationId={}",
            serviceId, relationType, artifact.getRelationId());
        return true;
    }
}
