package com.zj.pipeline.service;

import com.baomidou.mybatisplus.core.toolkit.Assert;
import com.zj.common.enums.ExecuteType;
import com.zj.contract.interaction.auth.IAuthService;
import com.zj.contract.interaction.git.CommitMessage;
import com.zj.contract.interaction.git.IGitRepositoryHandler;
import com.zj.contract.rpc.IMasterCommand;
import com.zj.contract.rpc.IMasterApi;
import com.zj.common.id.UniqueIdService;
import com.zj.contract.model.dispatch.DispatchTaskModel;
import com.zj.contract.model.pipeline.ConfigDetail;
import com.zj.contract.model.dispatch.PipelineDispatchResult;
import com.zj.contract.model.dispatch.StopDispatch;
import com.zj.contract.model.dispatch.StopDispatchResult;
import com.zj.contract.support.enums.LogType;
import com.zj.contract.support.enums.PipelineTriggerType;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.interaction.git.GitAccessInfo;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.pipeline.BindBranchBO;
import com.zj.domain.entity.bo.pipeline.PipelineArtifactBO;
import com.zj.domain.entity.bo.pipeline.PipelineBO;
import com.zj.domain.entity.bo.pipeline.PipelineDeploymentBO;
import com.zj.domain.entity.bo.pipeline.PipelineHistoryBO;
import com.zj.domain.entity.bo.pipeline.PipelineNodeBO;
import com.zj.domain.entity.bo.pipeline.PipelineServiceBindingBO;
import com.zj.domain.entity.bo.pipeline.PipelineStageBO;
import com.zj.domain.entity.bo.service.MicroserviceBO;
import com.zj.domain.entity.enums.ArtifactStatus;
import com.zj.domain.entity.enums.PipelineType;
import com.zj.domain.repository.pipeline.IBindBranchCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineActionQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineArtifactQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineDeploymentQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineServiceBindingCommandRepository;
import com.zj.infrastructure.repository.service.MicroServiceRepository;
import com.zj.pipeline.entity.dto.PipelineDto;
import com.zj.pipeline.entity.dto.PipelineExecuteDto;
import com.zj.pipeline.entity.dto.PipelineRollbackDto;
import com.zj.pipeline.entity.dto.PipelineRollbackResultDto;
import com.zj.pipeline.entity.dto.PipelineStatusDto;
import com.zj.pipeline.entity.enums.PipelineStatus;
import com.zj.pipeline.git.RepositoryFactory;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * @author guyuelan
 * @since 2021/9/28
 */
@Slf4j
@Service
public class PipelineService {

    private final PipelineNodeService pipelineNodeService;
    private final PipelineStageService pipelineStageService;
    private final PipelineHistoryService pipelineHistoryService;
    private final UniqueIdService uniqueIdService;
    private final IPipelineCommandRepository pipelineRepository;
    private final IBindBranchCommandRepository bindBranchRepository;
    private final MicroServiceRepository microServiceRepository;
    private final IMasterCommand masterCommand;
    private final IMasterApi masterInvoker;
    private final IPipelineServiceBindingCommandRepository bindingRepository;
    private final RepositoryFactory repositoryFactory;
    private final IPipelineArtifactQueryRepository artifactRepository;
    private final IPipelineActionQueryRepository actionRepository;
    private final IPipelineDeploymentQueryRepository deploymentRepository;
    private final IAuthService authService;

    public PipelineService(PipelineNodeService pipelineNodeService,
                           PipelineStageService pipelineStageService, PipelineHistoryService pipelineHistoryService,
                           UniqueIdService uniqueIdService, IPipelineCommandRepository pipelineRepository,
                           IBindBranchCommandRepository bindBranchRepository, MicroServiceRepository microServiceRepository,
                           IMasterCommand masterCommand, IMasterApi masterInvoker,
                           IPipelineServiceBindingCommandRepository bindingRepository,
                           RepositoryFactory repositoryFactory,
                           IPipelineArtifactQueryRepository artifactRepository,
                           IPipelineActionQueryRepository actionRepository,
                           IPipelineDeploymentQueryRepository deploymentRepository,
                           IAuthService authService) {
        this.pipelineNodeService = pipelineNodeService;
        this.pipelineStageService = pipelineStageService;
        this.pipelineHistoryService = pipelineHistoryService;
        this.uniqueIdService = uniqueIdService;
        this.pipelineRepository = pipelineRepository;
        this.bindBranchRepository = bindBranchRepository;
        this.microServiceRepository = microServiceRepository;
        this.masterCommand = masterCommand;
        this.masterInvoker = masterInvoker;
        this.bindingRepository = bindingRepository;
        this.repositoryFactory = repositoryFactory;
        this.artifactRepository = artifactRepository;
        this.actionRepository = actionRepository;
        this.deploymentRepository = deploymentRepository;
        this.authService = authService;
    }

    @Transactional
    public boolean updatePipeline(String service, String pipelineId, PipelineDto pipelineDto) {
        Assert.notEmpty(service, "service can not be empty");
        PipelineBO oldPipeline = getPipelineDetail(pipelineId);
        if (Objects.isNull(oldPipeline)) {
            throw new ApiException(ErrorCode.NOT_FOUND_PIPELINE);
        }
        checkPipelineUpdatable(oldPipeline);
        if (!Objects.equals(oldPipeline.getServiceId(), service)) {
            throw new ApiException(ErrorCode.PIPELINE_NOT_BELONG_SERVICE);
        }

        PrPipelineValidator.validate(oldPipeline.getStage(), pipelineDto.getStageList(), actionRepository);
        PipelineBO pipelineBO = OrikaUtil.convert(pipelineDto, PipelineBO.class);
        // service_id / stage 不允许通过更新接口修改
        pipelineBO.setPipelineId(pipelineId);
        pipelineBO.setServiceId(null);
        pipelineBO.setStage(null);
        boolean result = pipelineRepository.updatePipeline(pipelineBO);
        if (!result) {
            throw new ApiException(ErrorCode.UPDATE_PIPELINE_ERROR);
        }

        List<PipelineStageBO> stageList = pipelineBO.getStageList();
        //保留写入前的阶段快照，供后续比对哪些节点已被删除
        List<PipelineStageBO> temp = OrikaUtil.convertList(stageList, PipelineStageBO.class);
        addOrUpdateNode(pipelineId, stageList);

        //删除不存在的节点
        deleteNotExistStageAndNodes(oldPipeline, temp);
        return true;
    }

    private void deleteNotExistStageAndNodes(PipelineBO oldPipeline, List<PipelineStageBO> stageList) {
        if (CollectionUtils.isEmpty(stageList)) {
            return;
        }
        List<String> nodeIds = stageList.stream().map(PipelineStageBO::getNodes)
                .flatMap(Collection::stream).filter(Objects::nonNull).map(PipelineNodeBO::getNodeId)
                .collect(Collectors.toList());

        List<String> notExistNodes = oldPipeline.getStageList().stream().map(PipelineStageBO::getNodes)
                .filter(CollectionUtils::isNotEmpty).flatMap(Collection::stream)
                .map(PipelineNodeBO::getNodeId).filter(nodeId -> !nodeIds.contains(nodeId))
                .collect(Collectors.toList());

        //如果node节点未变更则直接退出
        if (CollectionUtils.isNotEmpty(notExistNodes)) {
            boolean deleteNodeIds = pipelineNodeService.deleteNodeIds(notExistNodes);
            log.info("delete node result={}", deleteNodeIds);
        }

        List<String> newStageIds = stageList.stream().map(PipelineStageBO::getStageId)
                .collect(Collectors.toList());
        List<String> notExistStages = oldPipeline.getStageList().stream()
                .map(PipelineStageBO::getStageId).filter(stageId -> !newStageIds.contains(stageId))
                .collect(Collectors.toList());
        if (CollectionUtils.isNotEmpty(notExistStages)) {
            boolean deletePipelineStages = pipelineStageService.deletePipelineStages(notExistStages);
            log.info("delete stage result={}", deletePipelineStages);
        }
    }

    private void addOrUpdateNode(String pipelineId, List<PipelineStageBO> stageList) {
        if (CollectionUtils.isEmpty(stageList)) {
            return;
        }

        // 库里已存在的节点：存在则更新，不存在（编排中新增的节点）则按新节点入库
        Set<String> existNodeIds = pipelineNodeService.getPipelineNodes(pipelineId).stream()
                .map(PipelineNodeBO::getNodeId).collect(Collectors.toSet());
        AtomicInteger sortOrder = new AtomicInteger(0);
        stageList.forEach(stageDto -> {
            PipelineStageBO stage = pipelineStageService.getPipelineStage(stageDto.getStageId());
            if (Objects.isNull(stage)) {
                createNewStage(pipelineId, stageDto, sortOrder);
                return;
            }

            //修改stage节点
            stageDto.setSortOrder(sortOrder.incrementAndGet());
            boolean updateStage = pipelineStageService.updateStage(stageDto);
            log.info("update stage result={}", updateStage);

            //修改node节点
            List<PipelineNodeBO> stageDtoNodes = stageDto.getNodes();
            if (CollectionUtils.isNotEmpty(stageDtoNodes)) {
                stageDtoNodes.forEach(dto -> {
                    dto.setSortOrder(sortOrder.incrementAndGet());
                    if (!existNodeIds.contains(dto.getNodeId())) {
                        dto.setNodeId(uniqueIdService.getUniqueId());
                        dto.setPipelineId(pipelineId);
                        dto.setStageId(stage.getStageId());
                        pipelineNodeService.saveNode(dto);
                        existNodeIds.add(dto.getNodeId());
                        return;
                    }
                    pipelineNodeService.updateNode(dto);
                });
            }
        });
    }


    public List<PipelineBO> listPipelines(String serviceId) {
        return pipelineRepository.getServicePipelines(serviceId);
    }

    @Transactional
    public Boolean deletePipeline(String serviceId, String pipelineId) {
        checkPipelineAndService(serviceId, pipelineId);
        return deletePipelineCascade(pipelineId);
    }

    /**
     * 级联删除流水线及其阶段、节点、绑定与执行历史，供手工删除与模版应用替换旧流水线复用
     */
    @Transactional
    public boolean deletePipelineCascade(String pipelineId) {
        try {
            boolean deleteHistory = pipelineHistoryService.deleteByPipelineId(pipelineId);
            List<String> nodeIds = pipelineNodeService.getPipelineNodes(pipelineId).stream().map(PipelineNodeBO::getNodeId).collect(Collectors.toList());
            boolean deleteRecord = masterCommand.deleteNodeRecords(nodeIds);
            boolean deleteBind = bindBranchRepository.deleteByPipelineId(pipelineId);
            boolean deleteStage = pipelineStageService.deleteStagesByPipelineId(pipelineId);
            boolean deleteNode = pipelineNodeService.deleteByPipeline(pipelineId);
            boolean deleteBinding = bindingRepository.deleteByPipelineId(pipelineId);
            log.info("delete stage and node result stage = {} node={} bind={} deleteHistory={} deleteRecord={} deleteBinding={}",
                    deleteStage, deleteNode, deleteBind, deleteHistory, deleteRecord, deleteBinding);
            return pipelineRepository.deletePipeline(pipelineId);
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            log.info("delete pipeline error pipelineId={}", pipelineId, e);
            throw new ApiException(ErrorCode.DELETE_PIPELINE_ERROR);
        }
    }

    private void checkPipelineAndService(String serviceId, String pipelineId) {
        checkService(serviceId);

        PipelineBO pipeline = pipelineRepository.getPipeline(pipelineId);
        if (Objects.isNull(pipeline)) {
            log.info("can not find pipeline = {}", pipelineId);
            throw new ApiException(ErrorCode.PIPELINE_NOT_BIND);
        }

        checkPipelineDeletable(pipeline);

        if (!Objects.equals(pipeline.getServiceId(), serviceId)) {
            log.info("pipeline not belong service pipelineId={} serviceId={}", pipelineId, serviceId);
            throw new ApiException(ErrorCode.PIPELINE_NOT_BELONG_SERVICE);
        }
    }

    private void checkPipelineUpdatable(PipelineBO pipeline) {
        if (isSystemPipeline(pipeline)) {
            throw new ApiException(ErrorCode.SYSTEM_PIPELINE_LOCKED);
        }
    }

    private void checkPipelineDeletable(PipelineBO pipeline) {
        if (isSystemPipeline(pipeline)) {
            throw new ApiException(ErrorCode.SYSTEM_PIPELINE_LOCKED);
        }
        if (isGlobalStage(pipeline.getStage())) {
            throw new ApiException(ErrorCode.STAGE_PIPELINE_UNDELETABLE);
        }
    }

    /**
     * 是否为全局共享的系统流水线（预发/生产默认流水线，serviceId 为空）
     */
    public static boolean isSystemPipeline(PipelineBO pipeline) {
        return Objects.nonNull(pipeline)
                && Objects.equals(PipelineBO.SCOPE_SYSTEM, pipeline.getScope());
    }

    /**
     * 是否为预发/生产阶段
     */
    public static boolean isGlobalStage(String stage) {
        return Objects.equals(PipelineBO.STAGE_STAGING, stage)
                || Objects.equals(PipelineBO.STAGE_PROD, stage);
    }

    @Transactional
    public String createPipeline(PipelineDto pipelineDto) {
        return doCreatePipeline(OrikaUtil.convert(pipelineDto, PipelineBO.class));
    }

    /**
     * 从模版复制创建流水线。stageId / nodeId 由 createNewStage 重新生成，
     * 模版里的 id 只用于模版内部渲染
     */
    @Transactional
    public String createPipelineFromTemplate(PipelineBO pipelineBO) {
        return doCreatePipeline(pipelineBO);
    }

    private String doCreatePipeline(PipelineBO pipelineBO) {
        String serviceId = pipelineBO.getServiceId();
        MicroserviceBO serviceDetail = StringUtils.isNotBlank(serviceId) ? checkService(serviceId) : null;
        if (StringUtils.isBlank(pipelineBO.getScope())) {
            pipelineBO.setScope(PipelineBO.SCOPE_SERVICE);
        }
        if (Objects.equals(pipelineBO.getPipelineType(), PipelineType.PUBLISH.getType())
                && Objects.isNull(serviceDetail)) {
            throw new ApiException(ErrorCode.NOT_FOUND_SERVICE);
        }

        checkPublishPipelineExist(pipelineBO);
        PrPipelineValidator.validate(pipelineBO.getStage(), pipelineBO.getStageList(), actionRepository);

        String pipelineId = uniqueIdService.getUniqueId();
        pipelineBO.setPipelineId(pipelineId);
        pipelineBO.setPipelineStatus(PipelineStatus.NORMAL.getType());
        boolean result = pipelineRepository.createPipeline(pipelineBO);
        if (!result) {
            throw new ApiException(ErrorCode.CREATE_PIPELINE);
        }

        AtomicInteger atomicInteger = new AtomicInteger(0);
        int sum = pipelineBO.getStageList().stream()
                .mapToInt(stageDto -> createNewStage(pipelineId, stageDto, atomicInteger)).sum();
        log.info("log pipeline create stage count={} pipelineId={}", sum, pipelineId);

        if (Objects.equals(pipelineBO.getPipelineType(), PipelineType.PUBLISH.getType())) {
            boolean saveGitBranch = createMasterBranchBind(pipelineId, serviceDetail);
            log.info("save bind git master branch result={}", saveGitBranch);
        }
        return pipelineId;
    }

    private MicroserviceBO checkService(String serviceId) {
        MicroserviceBO serviceDetail = microServiceRepository.queryServiceDetail(serviceId);
        if (Objects.isNull(serviceDetail)) {
            log.info("can not find service ={}", serviceId);
            throw new ApiException(ErrorCode.NOT_FOUND_SERVICE);
        }
        return serviceDetail;
    }

    private boolean createMasterBranchBind(String pipelineId, MicroserviceBO serviceDetail) {
        BindBranchBO bindBranchBO = new BindBranchBO();
        bindBranchBO.setBindId(uniqueIdService.getUniqueId());
        bindBranchBO.setPipelineId(pipelineId);
        bindBranchBO.setGitBranch(serviceDetail.getServiceConfig().getServiceContext().getMainBranch());
        bindBranchBO.setGitUrl(serviceDetail.getGitUrl());
        bindBranchBO.setIsChoose(true);
        return bindBranchRepository.saveGitBranch(bindBranchBO);
    }

    private void checkPublishPipelineExist(PipelineBO pipeline) {
        if (!Objects.equals(pipeline.getPipelineType(), PipelineType.PUBLISH.getType())) {
            return;
        }
        PipelineBO publishPipeline = pipelineRepository.getPublishPipeline(pipeline.getServiceId());
        if (Objects.nonNull(publishPipeline)) {
            throw new ApiException(ErrorCode.PUBLISH_PIPELINE_EXIST);
        }
    }

    private Integer createNewStage(String pipelineId, PipelineStageBO stageDto,
                                   AtomicInteger atomicOrder) {
        String stageId = uniqueIdService.getUniqueId();
        PipelineStageBO pipelineStage = new PipelineStageBO();
        pipelineStage.setPipelineId(pipelineId);
        pipelineStage.setStageName(stageDto.getStageName());
        pipelineStage.setStageId(stageId);
        pipelineStage.setConfigId(stageDto.getConfigId());
        pipelineStage.setType(stageDto.getType());
        pipelineStage.setSortOrder(atomicOrder.incrementAndGet());
        pipelineStageService.saveStage(pipelineStage);

        stageDto.getNodes().forEach(nodeDto -> {
            PipelineNodeBO pipelineNode = new PipelineNodeBO();
            pipelineNode.setNodeId(uniqueIdService.getUniqueId());
            pipelineNode.setPipelineId(pipelineId);
            pipelineNode.setStageId(stageId);
            pipelineNode.setType(nodeDto.getType());
            pipelineNode.setNodeName(nodeDto.getNodeName());
            pipelineNode.setParallel(Boolean.TRUE.equals(nodeDto.getParallel()));
            pipelineNode.setConfigDetail(nodeDto.getConfigDetail());
            pipelineNode.setSortOrder(atomicOrder.incrementAndGet());
            pipelineNodeService.saveNode(pipelineNode);
        });
        return atomicOrder.get();
    }

    public PipelineBO getPipeline(String pipelineId) {
        return pipelineRepository.getPipeline(pipelineId);
    }

    public String execute(String pipelineId) {
        return execute(pipelineId, null);
    }

    /**
     * 运行流水线。executeDto 为空时分支取流水线绑定关系，与改造前行为一致
     */
    public String execute(String pipelineId, PipelineExecuteDto executeDto) {
        PipelineBO pipeline = getPipeline(pipelineId);
        if (Objects.isNull(pipeline)) {
            log.info("can not find pipeline pipelineId={}", pipelineId);
            throw new ApiException(ErrorCode.NOT_FIND_PIPELINE);
        }
        if (Objects.equals(PipelineBO.STAGE_PR, pipeline.getStage())) {
            throw new ApiException(ErrorCode.PR_PIPELINE_MANUAL_NOT_ALLOWED);
        }

        PipelineExecuteDto request = Objects.isNull(executeDto) ? new PipelineExecuteDto() : executeDto;
        String serviceId = resolveExecuteServiceId(pipeline, request);
        PipelineArtifactBO artifact = validateStageRun(pipeline, request, serviceId);
        PipelineHistoryBO latestHistory = pipelineHistoryService.getLatestPipelineHistory(serviceId,
                pipeline.getPipelineId());
        if (Objects.nonNull(latestHistory) && Objects.equals(latestHistory.getPipelineStatus(),
                ProcessStatus.RUNNING.getType())) {
            log.info("pipeline is running , can not run again={}", pipeline.getPipelineId());
            throw new ApiException(ErrorCode.PIPELINE_IS_RUNNING);
        }

        DispatchTaskModel dispatchTaskModel = new DispatchTaskModel();
        dispatchTaskModel.setSourceIds(Collections.singletonList(pipelineId));
        dispatchTaskModel.setSourceName(pipeline.getPipelineName());
        dispatchTaskModel.setTriggerType(PipelineTriggerType.MANUAL.getType());
        dispatchTaskModel.setServiceId(serviceId);
        dispatchTaskModel.setArtifactId(
                Objects.nonNull(artifact) ? artifact.getArtifactId() : null);
        dispatchTaskModel.setUser(authService.getCurrentUserId());
        dispatchTaskModel.setBranch(request.getBranch());
        dispatchTaskModel.setParamList(request.getParamList());
        fillCommitInfo(dispatchTaskModel, serviceId,
                resolveCommitBranch(pipelineId, request.getBranch(), artifact));
        PipelineDispatchResult dispatchResult = masterInvoker.startPipelineTask(dispatchTaskModel);
        if (!dispatchResult.accepted()) {
            log.info("execute pipeline error pipelineId={} message={}", pipelineId,
                    dispatchResult.getMessage());
            throw new ApiException(ErrorCode.RUN_PIPELINE_ERROR);
        }
        return dispatchResult.getHistoryId();
    }

    /**
     * 获取服务的PR发布流水线，每服务固定一条
     */
    public PipelineBO getServicePrPipeline(String serviceId) {
        List<PipelineBO> pipelines = pipelineRepository.getServiceStagePipelines(serviceId,
                PipelineBO.STAGE_PR);
        return CollectionUtils.isEmpty(pipelines) ? null : pipelines.get(0);
    }

    /**
     * 触发服务PR发布流水线：允许同一服务不同PR并发运行，由PR服务控制同一PR旧运行停止
     */
    public String executePrPipeline(PipelineBO pipeline, String serviceId, String branch, String prId,
            String user) {
        if (Objects.isNull(pipeline)) {
            throw new ApiException(ErrorCode.PR_PIPELINE_NOT_CONFIGURED);
        }
        DispatchTaskModel dispatchTaskModel = new DispatchTaskModel();
        dispatchTaskModel.setSourceIds(Collections.singletonList(pipeline.getPipelineId()));
        dispatchTaskModel.setSourceName(pipeline.getPipelineName());
        dispatchTaskModel.setTriggerType(PipelineTriggerType.PR.getType());
        dispatchTaskModel.setServiceId(serviceId);
        dispatchTaskModel.setPrId(prId);
        dispatchTaskModel.setBranch(branch);
        dispatchTaskModel.setUser(StringUtils.isNotBlank(user) ? user : authService.getCurrentUserId());
        fillCommitInfo(dispatchTaskModel, serviceId, branch);
        PipelineDispatchResult dispatchResult = masterInvoker.startPipelineTask(dispatchTaskModel);
        if (!dispatchResult.accepted()) {
            log.info("execute pr pipeline error pipelineId={} prId={} message={}",
                    pipeline.getPipelineId(), prId, dispatchResult.getMessage());
            throw new ApiException(ErrorCode.RUN_PIPELINE_ERROR);
        }
        return dispatchResult.getHistoryId();
    }

    /**
     * 回滚 / 重新部署到指定制品：仅预发、生产阶段支持，按绑定解析生效流水线后以 ROLLBACK 触发
     */
    public PipelineRollbackResultDto rollback(String serviceId, PipelineRollbackDto rollbackDto) {
        checkService(serviceId);
        PipelineRollbackDto request = Objects.isNull(rollbackDto) ? new PipelineRollbackDto() : rollbackDto;
        String stage = request.getStage();
        if (!isGlobalStage(stage)) {
            throw new ApiException(ErrorCode.DEPLOY_STAGE_INVALID);
        }
        PipelineBO pipeline = resolveStagePipeline(serviceId, stage);
        if (Objects.isNull(pipeline)) {
            throw new ApiException(ErrorCode.SYSTEM_PIPELINE_NOT_CONFIGURED);
        }
        PipelineArtifactBO artifact = resolveRollbackArtifact(serviceId, stage, request);
        PipelineHistoryBO latestHistory = pipelineHistoryService.getLatestPipelineHistory(serviceId,
                pipeline.getPipelineId());
        if (Objects.nonNull(latestHistory) && Objects.equals(latestHistory.getPipelineStatus(),
                ProcessStatus.RUNNING.getType())) {
            log.info("pipeline is running , can not rollback={}", pipeline.getPipelineId());
            throw new ApiException(ErrorCode.PIPELINE_IS_RUNNING);
        }

        DispatchTaskModel dispatchTaskModel = new DispatchTaskModel();
        dispatchTaskModel.setSourceIds(Collections.singletonList(pipeline.getPipelineId()));
        dispatchTaskModel.setSourceName(pipeline.getPipelineName());
        dispatchTaskModel.setTriggerType(PipelineTriggerType.ROLLBACK.getType());
        dispatchTaskModel.setServiceId(serviceId);
        dispatchTaskModel.setArtifactId(artifact.getArtifactId());
        dispatchTaskModel.setUser(authService.getCurrentUserId());
        dispatchTaskModel.setCommitId(artifact.getCommitId());
        dispatchTaskModel.setCommitUser(artifact.getCommitUser());
        dispatchTaskModel.setCommitMessage(artifact.getCommitMessage());
        PipelineDispatchResult dispatchResult = masterInvoker.startPipelineTask(dispatchTaskModel);
        if (!dispatchResult.accepted()) {
            log.info("rollback pipeline error serviceId={} stage={} message={}", serviceId, stage,
                    dispatchResult.getMessage());
            throw new ApiException(ErrorCode.RUN_PIPELINE_ERROR);
        }
        PipelineRollbackResultDto result = new PipelineRollbackResultDto();
        result.setHistoryId(dispatchResult.getHistoryId());
        return result;
    }

    /**
     * 解析应用某阶段生效流水线：优先取该服务该阶段的专属流水线，兼容旧绑定与全局系统流水线
     */
    private PipelineBO resolveStagePipeline(String serviceId, String stage) {
        List<PipelineBO> stagePipelines = pipelineRepository.getServiceStagePipelines(serviceId,
                stage);
        if (CollectionUtils.isNotEmpty(stagePipelines)) {
            return stagePipelines.get(0);
        }
        PipelineServiceBindingBO existBinding = bindingRepository.getBinding(serviceId, stage);
        if (Objects.nonNull(existBinding) && StringUtils.isNotBlank(existBinding.getPipelineId())) {
            PipelineBO dedicated = pipelineRepository.getPipeline(existBinding.getPipelineId());
            if (isValidDedicatedStagePipeline(dedicated, serviceId, stage)) {
                return dedicated;
            }
        }
        return pipelineRepository.getSystemPipeline(stage);
    }

    private boolean isValidDedicatedStagePipeline(PipelineBO pipeline, String serviceId, String stage) {
        if (Objects.isNull(pipeline) || isSystemPipeline(pipeline)
                || !Objects.equals(pipeline.getServiceId(), serviceId)) {
            return false;
        }
        if (StringUtils.isBlank(pipeline.getStage())) {
            if (StringUtils.isBlank(pipeline.getTemplateId())) {
                return Objects.equals(PipelineBO.STAGE_DEV, stage);
            }
            return true;
        }
        return Objects.equals(pipeline.getStage(), stage);
    }

    private PipelineArtifactBO resolveRollbackArtifact(String serviceId, String stage,
            PipelineRollbackDto request) {
        String artifactId = request.getArtifactId();
        if (StringUtils.isNotBlank(request.getDeploymentId())) {
            PipelineDeploymentBO deployment = deploymentRepository.getDeployment(request.getDeploymentId());
            if (Objects.isNull(deployment) || !Objects.equals(deployment.getServiceId(), serviceId)
                    || !Objects.equals(deployment.getStage(), stage)) {
                throw new ApiException(ErrorCode.NOT_FOUND_DEPLOYMENT);
            }
            artifactId = deployment.getArtifactId();
        }
        if (StringUtils.isBlank(artifactId)) {
            throw new ApiException(ErrorCode.ROLLBACK_TARGET_REQUIRED);
        }
        PipelineArtifactBO artifact = artifactRepository.getArtifact(artifactId);
        if (Objects.isNull(artifact)) {
            throw new ApiException(ErrorCode.NOT_FOUND_ARTIFACT);
        }
        if (!Objects.equals(artifact.getServiceId(), serviceId)) {
            throw new ApiException(ErrorCode.ARTIFACT_NOT_BELONG_SERVICE);
        }
        if (!Objects.equals(artifact.getStatus(), ArtifactStatus.AVAILABLE.getType())) {
            throw new ApiException(ErrorCode.ARTIFACT_NOT_AVAILABLE);
        }
        String targetArtifactId = artifactId;
        boolean deployed = deploymentRepository.listDeployments(serviceId, stage, null).stream()
                .anyMatch(item -> Objects.equals(item.getArtifactId(), targetArtifactId));
        if (!deployed) {
            throw new ApiException(ErrorCode.ROLLBACK_ARTIFACT_NOT_DEPLOYED);
        }
        return artifact;
    }

    /**
     * 解析本次运行归属的服务：系统共享流水线由请求显式指定服务，且该服务不能已有同阶段专用流水线
     */
    private String resolveExecuteServiceId(PipelineBO pipeline, PipelineExecuteDto executeDto) {
        if (!isSystemPipeline(pipeline)) {
            String serviceId = pipeline.getServiceId();
            if (StringUtils.isNotBlank(executeDto.getServiceId())
                    && !Objects.equals(executeDto.getServiceId(), serviceId)) {
                throw new ApiException(ErrorCode.PIPELINE_NOT_BELONG_SERVICE);
            }
            return serviceId;
        }
        String serviceId = executeDto.getServiceId();
        if (StringUtils.isBlank(serviceId)) {
            throw new ApiException(ErrorCode.PIPELINE_SERVICE_REQUIRED);
        }
        checkService(serviceId);
        List<PipelineBO> dedicatedPipelines = pipelineRepository.getServiceStagePipelines(serviceId,
                pipeline.getStage());
        if (CollectionUtils.isNotEmpty(dedicatedPipelines)) {
            throw new ApiException(ErrorCode.SERVICE_DEDICATED_PIPELINE_EXIST);
        }
        return serviceId;
    }

    /**
     * 预发/生产阶段流水线（系统共享或应用专用）只能选择不可变制品运行，
     * 禁止按分支/发布参数直发，且流水线内不允许包含构建节点
     */
    private PipelineArtifactBO validateStageRun(PipelineBO pipeline, PipelineExecuteDto request,
            String serviceId) {
        if (!isSystemPipeline(pipeline) && !isGlobalStage(pipeline.getStage())) {
            return null;
        }
        if (StringUtils.isBlank(request.getArtifactId())) {
            throw new ApiException(ErrorCode.ARTIFACT_REQUIRED);
        }
        if (StringUtils.isNotBlank(request.getBranch()) || hasPublishParam(request.getParamList())) {
            throw new ApiException(ErrorCode.SYSTEM_PIPELINE_BRANCH_NOT_ALLOWED);
        }
        checkNoBuildNode(pipeline.getPipelineId());
        PipelineArtifactBO artifact = artifactRepository.getArtifact(request.getArtifactId());
        if (Objects.isNull(artifact)) {
            throw new ApiException(ErrorCode.NOT_FOUND_ARTIFACT);
        }
        if (!Objects.equals(artifact.getServiceId(), serviceId)) {
            throw new ApiException(ErrorCode.ARTIFACT_NOT_BELONG_SERVICE);
        }
        if (!Objects.equals(artifact.getStatus(), ArtifactStatus.AVAILABLE.getType())) {
            throw new ApiException(ErrorCode.ARTIFACT_NOT_AVAILABLE);
        }
        return artifact;
    }

    private boolean hasPublishParam(Map<String, Object> paramList) {
        if (MapUtils.isEmpty(paramList)) {
            return false;
        }
        return isNotBlankValue(paramList.get("tagName")) || isNotBlankValue(
                paramList.get("version"));
    }

    private boolean isNotBlankValue(Object value) {
        return Objects.nonNull(value) && StringUtils.isNotBlank(String.valueOf(value));
    }

    private void checkNoBuildNode(String pipelineId) {
        List<PipelineNodeBO> nodes = pipelineNodeService.getPipelineNodes(pipelineId);
        if (CollectionUtils.isEmpty(nodes)) {
            return;
        }
        boolean hasBuild = nodes.stream().map(PipelineNodeBO::getConfigDetail)
                .filter(Objects::nonNull).map(ConfigDetail::getActionId)
                .filter(StringUtils::isNotBlank).map(actionRepository::getAction)
                .filter(Objects::nonNull).anyMatch(action -> Objects.equals(
                        ExecuteType.BUILD.name(), action.getExecuteType())
                        || Objects.equals(ExecuteType.ARTIFACT.name(), action.getExecuteType()));
        if (hasBuild) {
            throw new ApiException(ErrorCode.BUILD_NODE_NOT_ALLOWED_IN_STAGE);
        }
    }

    /**
     * 未显式指定分支时按流水线绑定关系补齐，制品运行以制品快照为准无需查询 Git
     */
    private String resolveCommitBranch(String pipelineId, String requestBranch,
            PipelineArtifactBO artifact) {
        if (StringUtils.isNotBlank(requestBranch)) {
            return requestBranch;
        }
        if (Objects.nonNull(artifact)) {
            return null;
        }
        BindBranchBO bindBranch = bindBranchRepository.getPipelineBindBranch(pipelineId);
        return Objects.isNull(bindBranch) ? null : bindBranch.getGitBranch();
    }

    /**
     * 取运行分支的最新提交写入历史。提交信息只用于展示，取不到不能阻塞运行
     */
    private void fillCommitInfo(DispatchTaskModel dispatchTaskModel, String serviceId, String branch) {
        if (StringUtils.isBlank(branch)) {
            return;
        }
        try {
            GitAccessInfo gitAccessInfo = repositoryFactory.getServiceRepositoryAccessInfo(serviceId);
            IGitRepositoryHandler repository = repositoryFactory.getRepository(gitAccessInfo.getGitType());
            List<CommitMessage> commits = repository.getBranchCommits(branch, gitAccessInfo);
            if (CollectionUtils.isEmpty(commits)) {
                return;
            }
            CommitMessage latestCommit = commits.get(0);
            dispatchTaskModel.setCommitId(latestCommit.getCommitId());
            dispatchTaskModel.setCommitUser(latestCommit.getCommitUser());
            dispatchTaskModel.setCommitMessage(latestCommit.getMessage());
        } catch (Exception e) {
            log.warn("get branch commit info error serviceId={} branch={}", serviceId, branch, e);
        }
    }

    public PipelineBO getPipelineDetail(String pipelineId) {
        PipelineBO pipeline = getPipeline(pipelineId);
        if (Objects.isNull(pipeline)) {
            throw new ApiException(ErrorCode.NOT_FIND_PIPELINE);
        }

        List<PipelineNodeBO> pipelineNodes = pipelineNodeService.getPipelineNodes(pipelineId);
        Map<String, List<PipelineNodeBO>> stageNodeMap = pipelineNodes.stream()
                .collect(Collectors.groupingBy(PipelineNodeBO::getStageId));

        List<PipelineStageBO> pipelineStages = pipelineStageService.sortPipelineNodes(pipelineId);
        List<PipelineStageBO> stageDTOList =
                pipelineStages.stream().peek(stage -> stage.setNodes(stageNodeMap.get(stage.getStageId())))
                        .collect(Collectors.toList());

        pipeline.setStageList(stageDTOList);
        return pipeline;
    }

    public Boolean pause(String historyId) {
        PipelineHistoryBO pipelineHistory = pipelineHistoryService.getPipelineHistory(historyId);
        if (Objects.isNull(pipelineHistory)) {
            return false;
        }

        StopDispatch stopDispatch = new StopDispatch();
        stopDispatch.setTargetId(historyId);
        stopDispatch.setLogType(LogType.PIPELINE);
        StopDispatchResult stopResult = masterInvoker.stopDispatch(stopDispatch);
        log.info("stop pipeline historyId={} status={} message={}", historyId,
                stopResult.getStatus(), stopResult.getMessage());
        return stopResult.accepted();
    }

    public List<PipelineBO> getServicePipelines(String serviceId) {
        return pipelineRepository.getServicePipelines(serviceId);
    }

    public List<PipelineStatusDto> getServicePipelineStatus(String serviceId) {
        List<PipelineBO> servicePipelines = pipelineRepository.getServicePipelines(serviceId);
        return servicePipelines.stream().filter(pipelineBO -> Objects.equals(pipelineBO.getPipelineType(),
                PipelineType.CUSTOM.getType())).map(pipelineBO -> {
            PipelineHistoryBO latestPipelineHistory = pipelineHistoryService.getLatestPipelineHistory(serviceId,
                    pipelineBO.getPipelineId());
            PipelineStatusDto pipelineStatusDto = new PipelineStatusDto();
            pipelineStatusDto.setPipelineId(pipelineBO.getPipelineId());
            pipelineStatusDto.setPipelineName(pipelineBO.getPipelineName());
            pipelineStatusDto.setPipelineType(pipelineBO.getPipelineType());
            Optional.ofNullable(latestPipelineHistory).ifPresent(history ->
                    pipelineStatusDto.setStatus(history.getPipelineStatus()));
            return pipelineStatusDto;
        }).collect(Collectors.toList());
    }

    public PipelineStatusDto getPipelineStatus(String pipelineId) {
        PipelineBO pipelineBO = pipelineRepository.getPipeline(pipelineId);
        PipelineStatusDto pipelineStatusDto = new PipelineStatusDto();
        pipelineStatusDto.setPipelineId(pipelineBO.getPipelineId());
        pipelineStatusDto.setPipelineName(pipelineBO.getPipelineName());
        pipelineStatusDto.setPipelineType(pipelineBO.getPipelineType());
        PipelineHistoryBO latestPipelineHistory = pipelineHistoryService.getLatestPipelineHistory(pipelineBO.getServiceId(),
                pipelineBO.getPipelineId());
        Optional.ofNullable(latestPipelineHistory).ifPresent(history ->
                pipelineStatusDto.setStatus(history.getPipelineStatus()));
        return pipelineStatusDto;
    }
}
