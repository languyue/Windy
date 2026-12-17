package com.zj.pipeline.service;

import com.baomidou.mybatisplus.core.toolkit.Assert;
import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.interaction.git.GitAccessInfo;
import com.zj.contract.interaction.git.IGitRepositoryHandler;
import com.zj.common.id.UniqueIdService;
import com.zj.common.utils.OrikaUtil;
import com.zj.contract.interaction.relation.IRelationTargetReader;
import com.zj.contract.interaction.relation.RelationTargetView;
import com.zj.domain.entity.bo.pipeline.CodeChangeBO;
import com.zj.domain.entity.bo.pipeline.BindBranchBO;
import com.zj.domain.entity.bo.pipeline.PipelineBO;
import com.zj.domain.entity.bo.pipeline.PublishBindBO;
import com.zj.domain.entity.bo.pipeline.RelationDemandBug;
import com.zj.domain.entity.bo.service.MicroserviceBO;
import com.zj.domain.repository.pipeline.IBindBranchQueryRepository;
import com.zj.domain.repository.pipeline.ICodeChangeCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineQueryRepository;
import com.zj.domain.repository.pipeline.IPublishBindQueryRepository;
import com.zj.domain.repository.service.IMicroServiceQueryRepository;
import com.zj.pipeline.entity.dto.CodeChangeDto;
import com.zj.pipeline.entity.dto.CodeChangeResult;
import com.zj.pipeline.git.RepositoryFactory;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * @author guyuelan
 * @since 2021/10/15
 */
@Slf4j
@Service
public class CodeChangeService {

    private final RepositoryFactory repositoryFactory;
    private final IMicroServiceQueryRepository serviceRepository;
    private final UniqueIdService uniqueIdService;
    private final ICodeChangeCommandRepository codeChangeRepository;
    private final IRelationTargetReader relationTargetReader;
    private final IPipelineQueryRepository pipelineRepository;
    private final IBindBranchQueryRepository bindBranchRepository;
    private final IPublishBindQueryRepository publishBindRepository;

    public CodeChangeService(RepositoryFactory repositoryFactory, IMicroServiceQueryRepository serviceRepository,
                             UniqueIdService uniqueIdService, ICodeChangeCommandRepository codeChangeRepository,
                             IRelationTargetReader relationTargetReader, IPipelineQueryRepository pipelineRepository,
                             IBindBranchQueryRepository bindBranchRepository,
                             IPublishBindQueryRepository publishBindRepository) {
        this.repositoryFactory = repositoryFactory;
        this.serviceRepository = serviceRepository;
        this.uniqueIdService = uniqueIdService;
        this.codeChangeRepository = codeChangeRepository;
        this.relationTargetReader = relationTargetReader;
        this.pipelineRepository = pipelineRepository;
        this.bindBranchRepository = bindBranchRepository;
        this.publishBindRepository = publishBindRepository;
    }

    public CodeChangeBO getCodeChange(String serviceId, String codeChangeId) {
        Assert.notEmpty(serviceId, "serviceId can not be null");
        return codeChangeRepository.getCodeChange(codeChangeId);
    }

    public CodeChangeResult createCodeChange(CodeChangeDto codeChangeDto) {
        CodeChangeResult result = new CodeChangeResult();
        result.setBranch(codeChangeDto.getChangeBranch());
        //同一服务同一分支重复创建时直接复用，避免撞上 service_id + change_branch 唯一键
        CodeChangeBO existChange = codeChangeRepository.getServiceChanges(codeChangeDto.getServiceId())
                .stream().filter(change -> Objects.equals(change.getChangeBranch(), codeChangeDto.getChangeBranch()))
                .findFirst().orElse(null);
        if (Objects.nonNull(existChange)) {
            result.setChangeId(existChange.getChangeId());
            result.setBranchCreated(false);
            return result;
        }

        GitAccessInfo gitAccessInfo = repositoryFactory.getServiceRepositoryAccessInfo(codeChangeDto.getServiceId());
        IGitRepositoryHandler repository = repositoryFactory.getRepository(gitAccessInfo.getGitType());
        boolean branchExist = repository.listBranch(gitAccessInfo).stream()
                .anyMatch(branch -> Objects.equals(branch, codeChangeDto.getChangeBranch()));
        if (!branchExist) {
            repository.createBranch(codeChangeDto.getChangeBranch(), gitAccessInfo);
        }
        result.setBranchCreated(!branchExist);
        codeChangeDto.setChangeId(uniqueIdService.getUniqueId());
        CodeChangeBO codeChange = OrikaUtil.convert(codeChangeDto, CodeChangeBO.class);
        codeChangeRepository.saveCodeChange(codeChange);
        result.setChangeId(codeChange.getChangeId());
        return result;
    }

    public boolean updateCodeChange(String serviceId, String codeChangeId, CodeChangeDto codeChangeDto) {
        CodeChangeBO codeChangeBO = getCodeChange(serviceId, codeChangeId);
        if (Objects.isNull(codeChangeBO)) {
            throw new ApiException(ErrorCode.NOT_FOUND_CODE_CHANGE);
        }

        CodeChangeBO codeChange = OrikaUtil.convert(codeChangeDto, CodeChangeBO.class);
        codeChange.setChangeId(codeChangeId);
        codeChange.setUpdateTime(System.currentTimeMillis());
        return codeChangeRepository.updateCodeChange(codeChange);
    }

    public PageSize<CodeChangeBO> listCodeChanges(String serviceId, Integer page, Integer size, String name) {
        checkServiceExist(serviceId);
        return codeChangeRepository.getServiceChangesPage(serviceId, page, size, name);
    }

    public CodeChangeResult deleteCodeChange(String serviceId, String codeChangeId) {
        CodeChangeBO codeChange = getCodeChange(serviceId, codeChangeId);
        CodeChangeResult result = new CodeChangeResult();
        if (Objects.isNull(codeChange)) {
            return result;
        }
        result.setChangeId(codeChange.getChangeId());
        result.setBranch(codeChange.getChangeBranch());
        boolean branchBound = isBranchBound(serviceId, codeChange.getChangeBranch());
        result.setBranchDeleted(false);
        if (!branchBound) {
            GitAccessInfo gitAccessInfo = repositoryFactory.getServiceRepositoryAccessInfo(serviceId);
            IGitRepositoryHandler repository = repositoryFactory.getRepository(gitAccessInfo.getGitType());
            boolean branchExist = repository.listBranch(gitAccessInfo).stream()
                    .anyMatch(branchName -> Objects.equals(branchName, codeChange.getChangeBranch()));
            if (branchExist) {
                repository.deleteBranch(codeChange.getChangeBranch(), gitAccessInfo);
                result.setBranchDeleted(true);
            }
        } else {
            log.info("branch is bound by pipeline or publish queue, keep branch serviceId={} branch={}",
                    serviceId, codeChange.getChangeBranch());
        }
        codeChangeRepository.deleteCodeChange(codeChangeId);
        return result;
    }

    /**
     * 分支被流水线绑定或在待发布队列时不删分支，避免把正在使用的分支删掉
     */
    private boolean isBranchBound(String serviceId, String branch) {
        boolean inPublishQueue = publishBindRepository.getServicePublishes(serviceId).stream()
                .map(PublishBindBO::getBranch).anyMatch(branchName -> Objects.equals(branchName, branch));
        if (inPublishQueue) {
            return true;
        }
        List<PipelineBO> pipelines = pipelineRepository.getServicePipelines(serviceId);
        return pipelines.stream()
                .flatMap(pipeline -> bindBranchRepository.getPipelineRelatedBranches(pipeline.getPipelineId()).stream())
                .map(BindBranchBO::getGitBranch).anyMatch(branchName -> Objects.equals(branchName, branch));
    }

    public List<RelationDemandBug> queryRelationIds(String queryName) {
        try {
            List<RelationTargetView> targets = relationTargetReader.searchByName(queryName);
            return targets.stream().map(target -> new RelationDemandBug(target.getRelationId(),
                    target.getRelationType(), target.getRelationName())).collect(Collectors.toList());
        } catch (Exception e) {
            log.info("query related demand or bug or work error", e);
        }
        return Collections.emptyList();
    }

    private void checkServiceExist(String serviceId) {
        MicroserviceBO serviceDetail = serviceRepository.queryServiceDetail(serviceId);
        if (Objects.isNull(serviceDetail)) {
            log.warn("can not find serviceId ={}", serviceId);
            throw new ApiException(ErrorCode.NOT_FOUND_SERVICE);
        }
    }
}
