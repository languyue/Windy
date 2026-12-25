package com.zj.pipeline.service;

import com.zj.contract.interaction.auth.IAuthService;
import com.zj.common.enums.ExecuteType;
import com.zj.common.id.UniqueIdService;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.support.json.ContractJson;
import com.zj.contract.model.pipeline.ConfigDetail;
import com.zj.contract.model.rpc.PageSize;
import com.zj.domain.entity.bo.pipeline.PipelineBO;
import com.zj.domain.entity.bo.pipeline.PipelineServiceBindingBO;
import com.zj.domain.entity.bo.pipeline.PipelineNodeBO;
import com.zj.domain.entity.bo.pipeline.PipelineStageBO;
import com.zj.domain.entity.bo.pipeline.PipelineTemplateBO;
import com.zj.domain.entity.bo.service.MicroserviceBO;
import com.zj.domain.entity.enums.PipelineType;
import com.zj.domain.repository.pipeline.IPipelineActionQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineServiceBindingCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineStageQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineTemplateCommandRepository;
import com.zj.domain.repository.service.IMicroServiceQueryRepository;
import com.zj.pipeline.entity.dto.PipelineApplyResultDto;
import com.zj.pipeline.entity.dto.PipelineSystemPipelineDto;
import com.zj.pipeline.entity.dto.PipelineTemplateApplyDto;
import com.zj.pipeline.entity.dto.PipelineTemplateCopyDto;
import com.zj.pipeline.entity.dto.PipelineTemplateDto;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 流水线模版管理。
 *
 * <p>模版是编排快照，模版内部 stage/node 的 pipelineId 统一指向模版自身 templateId；
 * 复制/应用到服务或阶段时深拷贝并重新生成全部 stageId / nodeId。</p>
 *
 * <p>开发阶段服务可关联多个流水线模版（同一模版不可重复关联）；
 * 预发/生产阶段每个服务每个阶段仅能初始化一条专属流水线，初始化后不可删除，
 * 可继续增删改查节点与节点参数。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Service
public class PipelineTemplateService {

  /**
   * 模版允许的适用阶段
   */
  private static final List<String> TEMPLATE_STAGES = Arrays.asList("dev", "pr", "staging", "prod");

  /**
   * 可通过模版应用管理的全局阶段
   */
  private static final List<String> GLOBAL_STAGES = Arrays.asList("staging", "prod");

  private static final String DEFAULT_STAGE = "dev";

  private static final String LEGACY_COMMON_STAGE = "common";

  /**
   * 跨服务复制后必然失效的资源参数，复制时置空
   */
  private static final String TEST_TASK_ID = "taskId";

  private static final String DEPLOY_ENV_ID = "envId";

  private final IPipelineTemplateCommandRepository templateRepository;
  private final IPipelineServiceBindingCommandRepository bindingRepository;
  private final IMicroServiceQueryRepository serviceRepository;
  private final IPipelineQueryRepository pipelineRepository;
  private final IPipelineActionQueryRepository actionRepository;
  private final IPipelineStageQueryRepository pipelineStageRepository;
  private final PipelineService pipelineService;
  private final UniqueIdService uniqueIdService;
  private final IAuthService authService;

  public PipelineTemplateService(IPipelineTemplateCommandRepository templateRepository,
                                 IPipelineServiceBindingCommandRepository bindingRepository,
                                 IMicroServiceQueryRepository serviceRepository,
                                 IPipelineQueryRepository pipelineRepository,
                                 IPipelineActionQueryRepository actionRepository,
                                 IPipelineStageQueryRepository pipelineStageRepository,
                                 PipelineService pipelineService, UniqueIdService uniqueIdService,
                                 IAuthService authService) {
    this.templateRepository = templateRepository;
    this.bindingRepository = bindingRepository;
    this.serviceRepository = serviceRepository;
    this.pipelineRepository = pipelineRepository;
    this.actionRepository = actionRepository;
    this.pipelineStageRepository = pipelineStageRepository;
    this.pipelineService = pipelineService;
    this.uniqueIdService = uniqueIdService;
    this.authService = authService;
  }

  public PageSize<PipelineTemplateBO> listTemplates(String name, String stage, int page, int size) {
    return templateRepository.listTemplates(name, stage, page, size);
  }

  public PipelineTemplateBO getTemplate(String templateId) {
    PipelineTemplateBO template = templateRepository.getTemplate(templateId);
    if (Objects.isNull(template)) {
      throw new ApiException(ErrorCode.NOT_FOUND_TEMPLATE);
    }
    if (LEGACY_COMMON_STAGE.equals(template.getStage())) {
      template.setStage(DEFAULT_STAGE);
    }
    return template;
  }

  public String createTemplate(PipelineTemplateDto templateDto) {
    String stage = normalizeTemplateStage(templateDto.getStage());
    checkNoBuildNode(stage, templateDto.getStageList());
    PrPipelineValidator.validate(stage, templateDto.getStageList(), actionRepository);
    PipelineTemplateBO template = new PipelineTemplateBO();
    template.setTemplateId(uniqueIdService.getUniqueId());
    template.setTemplateName(templateDto.getTemplateName());
    template.setStage(stage);
    template.setDescription(templateDto.getDescription());
    template.setStageList(normalizeStages(template.getTemplateId(), templateDto.getStageList()));
    Optional.ofNullable(authService.getUserDetail()).ifPresent(userDetail -> {
      template.setCreateUser(userDetail.getUserId());
      template.setCreateUserName(userDetail.getUserName());
    });
    if (!templateRepository.createTemplate(template)) {
      throw new ApiException(ErrorCode.ERROR);
    }
    return template.getTemplateId();
  }

  public boolean updateTemplate(PipelineTemplateDto templateDto) {
    if (StringUtils.isBlank(templateDto.getTemplateId())) {
      throw new ApiException(ErrorCode.NOT_FOUND_TEMPLATE);
    }
    PipelineTemplateBO existTemplate = getTemplate(templateDto.getTemplateId());
    String stage = normalizeTemplateStage(templateDto.getStage());
    checkNoBuildNode(stage, templateDto.getStageList());
    PrPipelineValidator.validate(stage, templateDto.getStageList(), actionRepository);
    existTemplate.setTemplateName(templateDto.getTemplateName());
    existTemplate.setStage(stage);
    existTemplate.setDescription(templateDto.getDescription());
    existTemplate.setStageList(normalizeStages(existTemplate.getTemplateId(),
        templateDto.getStageList()));
    return templateRepository.updateTemplate(existTemplate);
  }

  public boolean deleteTemplate(String templateId) {
    getTemplate(templateId);
    return templateRepository.deleteTemplate(templateId);
  }

  /**
   * 基于模版复制创建服务流水线：dev 可关联多条（同一模版不可重复关联）；
   * staging / prod 每服务每阶段仅能初始化一条，初始化后不可删除
   */
  @Transactional
  public String copyTemplate(String templateId, PipelineTemplateCopyDto copyDto) {
    if (StringUtils.isBlank(copyDto.getStage())) {
      throw new ApiException(ErrorCode.TEMPLATE_STAGE_INVALID);
    }
    checkStage(copyDto.getStage(), TEMPLATE_STAGES);
    PipelineTemplateBO template = getTemplate(templateId);
    if (!Objects.equals(template.getStage(), copyDto.getStage())) {
      throw new ApiException(ErrorCode.TEMPLATE_STAGE_MISMATCH);
    }
    MicroserviceBO service = serviceRepository.queryServiceDetail(copyDto.getServiceId());
    if (Objects.isNull(service)) {
      throw new ApiException(ErrorCode.NOT_FOUND_SERVICE);
    }
    checkCopyStageUnique(copyDto.getServiceId(), copyDto.getStage(), templateId);

    String pipelineName = resolveCopyPipelineName(copyDto.getPipelineName(), service,
        copyDto.getStage());
    PipelineBO pipelineBO = buildServicePipeline(template, copyDto.getServiceId(),
        copyDto.getStage(), pipelineName);
    String pipelineId = pipelineService.createPipelineFromTemplate(pipelineBO);
    //开发流水线不再有「当前使用」，关联新流水线不重置已有开发流水线的节点参数覆盖
    templateRepository.increaseCopyCount(templateId);
    log.info("copy template templateId={} serviceId={} stage={} pipelineId={}", templateId,
        copyDto.getServiceId(), copyDto.getStage(), pipelineId);
    return pipelineId;
  }

  /**
   * dev：同一服务同一模版不可重复关联；staging / prod：每服务每阶段仅能初始化一条流水线
   */
  private void checkCopyStageUnique(String serviceId, String stage, String templateId) {
    List<PipelineBO> existing = pipelineRepository.getServiceStagePipelines(serviceId, stage);
    if (Objects.equals(PipelineBO.STAGE_DEV, stage)) {
      boolean linked = existing.stream()
          .anyMatch(pipeline -> Objects.equals(templateId, pipeline.getTemplateId()));
      if (linked) {
        throw new ApiException(ErrorCode.TEMPLATE_ALREADY_LINKED);
      }
      return;
    }
    if (CollectionUtils.isNotEmpty(existing)) {
      throw new ApiException(ErrorCode.STAGE_PIPELINE_EXISTS);
    }
  }

  private String resolveCopyPipelineName(String pipelineName, MicroserviceBO service,
      String stage) {
    if (StringUtils.isNotBlank(pipelineName)) {
      return pipelineName;
    }
    String serviceName = StringUtils.isNotBlank(service.getServiceName())
        ? service.getServiceName() : service.getServiceId();
    if (Objects.equals(PipelineBO.STAGE_STAGING, stage)) {
      return serviceName + "-预发流水线";
    }
    if (Objects.equals(PipelineBO.STAGE_PROD, stage)) {
      return serviceName + "-生产线流水线";
    }
    if (Objects.equals(PipelineBO.STAGE_PR, stage)) {
      return serviceName + "-PR发布流水线";
    }
    return null;
  }

  /**
   * 将模版应用为预发/生产流水线。
   *
   * <p>serviceId 为空时替换该阶段的全局默认流水线并重置所有跟随默认绑定的节点参数；
   * serviceId 非空时为该应用生成专用流水线，同一应用同阶段只保留最新一条。</p>
   */
  @Transactional
  public PipelineApplyResultDto applyTemplate(String templateId, PipelineTemplateApplyDto applyDto) {
    if (StringUtils.isBlank(applyDto.getStage())
        || !GLOBAL_STAGES.contains(applyDto.getStage())) {
      throw new ApiException(ErrorCode.APPLY_STAGE_INVALID);
    }
    PipelineTemplateBO template = getTemplate(templateId);
    if (!Objects.equals(template.getStage(), applyDto.getStage())) {
      throw new ApiException(ErrorCode.TEMPLATE_STAGE_MISMATCH);
    }
    checkNoBuildNode(applyDto.getStage(), template.getStageList());

    PipelineApplyResultDto result = new PipelineApplyResultDto();
    if (StringUtils.isBlank(applyDto.getServiceId())) {
      return applyGlobalPipeline(template, applyDto, result);
    }
    return applyServicePipeline(template, applyDto, result);
  }

  private PipelineApplyResultDto applyGlobalPipeline(PipelineTemplateBO template,
      PipelineTemplateApplyDto applyDto, PipelineApplyResultDto result) {
    String stage = applyDto.getStage();
    int resetAffected = resetDefaultBindings(stage);
    PipelineBO oldSystemPipeline = pipelineRepository.getSystemPipeline(stage);
    if (Objects.nonNull(oldSystemPipeline)) {
      pipelineService.deletePipelineCascade(oldSystemPipeline.getPipelineId());
    }
    PipelineBO pipelineBO = buildGlobalPipeline(template, stage, applyDto.getPipelineName());
    String pipelineId = pipelineService.createPipelineFromTemplate(pipelineBO);
    result.setPipelineId(pipelineId);
    result.setResetAffected(resetAffected);
    templateRepository.increaseCopyCount(template.getTemplateId());
    log.info("apply template as global pipeline templateId={} stage={} pipelineId={} resetAffected={}",
        template.getTemplateId(), stage, pipelineId, resetAffected);
    return result;
  }

  private PipelineApplyResultDto applyServicePipeline(PipelineTemplateBO template,
      PipelineTemplateApplyDto applyDto, PipelineApplyResultDto result) {
    String serviceId = applyDto.getServiceId();
    String stage = applyDto.getStage();
    MicroserviceBO service = serviceRepository.queryServiceDetail(serviceId);
    if (Objects.isNull(service)) {
      throw new ApiException(ErrorCode.NOT_FOUND_SERVICE);
    }
    PipelineServiceBindingBO existBinding = bindingRepository.getBinding(serviceId, stage);
    int resetAffected = Objects.nonNull(existBinding)
        && CollectionUtils.isNotEmpty(existBinding.getNodeParams()) ? 1 : 0;
    List<String> oldPipelineIds = collectServiceStagePipelineIds(serviceId, stage, existBinding);
    for (String oldPipelineId : oldPipelineIds) {
      pipelineService.deletePipelineCascade(oldPipelineId);
    }
    PipelineBO pipelineBO = buildServicePipeline(template, serviceId, stage,
        applyDto.getPipelineName());
    String pipelineId = pipelineService.createPipelineFromTemplate(pipelineBO);
    saveBinding(serviceId, stage, pipelineId);
    result.setPipelineId(pipelineId);
    result.setResetAffected(resetAffected);
    templateRepository.increaseCopyCount(template.getTemplateId());
    log.info("apply template as dedicated pipeline templateId={} serviceId={} stage={} pipelineId={}",
        template.getTemplateId(), serviceId, stage, pipelineId);
    return result;
  }

  /**
   * 删除某应用某阶段的专用流水线，重置为跟随全局默认流水线（所有应用共用）
   */
  @Transactional
  public boolean removeServicePipeline(String serviceId, String stage) {
    if (StringUtils.isBlank(stage) || !GLOBAL_STAGES.contains(stage)) {
      throw new ApiException(ErrorCode.TEMPLATE_STAGE_INVALID);
    }
    MicroserviceBO service = serviceRepository.queryServiceDetail(serviceId);
    if (Objects.isNull(service)) {
      throw new ApiException(ErrorCode.NOT_FOUND_SERVICE);
    }
    PipelineServiceBindingBO existBinding = bindingRepository.getBinding(serviceId, stage);
    List<String> oldPipelineIds = collectServiceStagePipelineIds(serviceId, stage, existBinding);
    for (String oldPipelineId : oldPipelineIds) {
      pipelineService.deletePipelineCascade(oldPipelineId);
    }
    return saveBinding(serviceId, stage, "");
  }

  /**
   * 查询预发/生产阶段全局默认流水线配置情况，固定返回 staging/prod 两项
   */
  public List<PipelineSystemPipelineDto> listSystemPipelines() {
    List<PipelineSystemPipelineDto> result = new ArrayList<>();
    for (String stage : GLOBAL_STAGES) {
      PipelineSystemPipelineDto dto = new PipelineSystemPipelineDto();
      dto.setStage(stage);
      dto.setScope(PipelineBO.SCOPE_SYSTEM);
      PipelineBO pipeline = pipelineRepository.getSystemPipeline(stage);
      if (Objects.nonNull(pipeline)) {
        dto.setPipelineId(pipeline.getPipelineId());
        dto.setPipelineName(pipeline.getPipelineName());
        dto.setServiceId("");
        dto.setTemplateId(pipeline.getTemplateId());
        dto.setTemplateName(pipeline.getTemplateName());
        dto.setStageCount(countStages(pipeline.getPipelineId()));
        dto.setUpdateTime(pipeline.getUpdateTime());
        dto.setScope(pipeline.getScope());
      }
      result.add(dto);
    }
    return result;
  }

  /**
   * 查询应用专用流水线列表，只返回预发/生产阶段
   */
  public List<PipelineSystemPipelineDto> listServicePipelines(String stage, String serviceId) {
    if (StringUtils.isBlank(stage) || !GLOBAL_STAGES.contains(stage)) {
      throw new ApiException(ErrorCode.TEMPLATE_STAGE_INVALID);
    }
    List<PipelineBO> pipelines = pipelineRepository.listDedicatedPipelines(stage, serviceId);
    if (CollectionUtils.isEmpty(pipelines)) {
      return Collections.emptyList();
    }
    Map<String, String> serviceNameCache = new HashMap<>();
    return pipelines.stream().map(pipeline -> {
      PipelineSystemPipelineDto dto = new PipelineSystemPipelineDto();
      dto.setStage(pipeline.getStage());
      dto.setPipelineId(pipeline.getPipelineId());
      dto.setPipelineName(pipeline.getPipelineName());
      dto.setServiceId(pipeline.getServiceId());
      dto.setServiceName(resolveServiceName(pipeline.getServiceId(), serviceNameCache));
      dto.setTemplateId(pipeline.getTemplateId());
      dto.setTemplateName(pipeline.getTemplateName());
      dto.setStageCount(countStages(pipeline.getPipelineId()));
      dto.setUpdateTime(pipeline.getUpdateTime());
      dto.setScope(pipeline.getScope());
      return dto;
    }).collect(Collectors.toList());
  }

  private String resolveServiceName(String serviceId, Map<String, String> cache) {
    if (StringUtils.isBlank(serviceId)) {
      return "";
    }
    if (cache.containsKey(serviceId)) {
      return cache.get(serviceId);
    }
    MicroserviceBO service = serviceRepository.queryServiceDetail(serviceId);
    String serviceName = Objects.isNull(service) ? serviceId : service.getServiceName();
    cache.put(serviceId, serviceName);
    return serviceName;
  }

  private int countStages(String pipelineId) {
    List<PipelineStageBO> stages = pipelineStageRepository.sortPipelineNodes(pipelineId);
    return CollectionUtils.isEmpty(stages) ? 0 : stages.size();
  }

  /**
   * 全局流水线替换前重置所有跟随默认绑定的节点参数，返回被重置参数的服务数量
   */
  private int resetDefaultBindings(String stage) {
    List<PipelineServiceBindingBO> stageBindings = bindingRepository.getBindingsByStage(stage);
    if (CollectionUtils.isEmpty(stageBindings)) {
      return 0;
    }
    int resetAffected = 0;
    for (PipelineServiceBindingBO binding : stageBindings) {
      if (hasValidDedicatedPipeline(binding)) {
        continue;
      }
      boolean hasParams = CollectionUtils.isNotEmpty(binding.getNodeParams());
      if (StringUtils.isNotBlank(binding.getPipelineId()) || hasParams) {
        saveBinding(binding.getServiceId(), stage, "");
        if (hasParams) {
          resetAffected++;
        }
      }
    }
    return resetAffected;
  }

  private boolean hasValidDedicatedPipeline(PipelineServiceBindingBO binding) {
    if (StringUtils.isBlank(binding.getPipelineId())) {
      return false;
    }
    PipelineBO bindingPipeline = pipelineRepository.getPipeline(binding.getPipelineId());
    return isDedicatedStagePipeline(bindingPipeline, binding.getServiceId(), binding.getStage());
  }

  private boolean isDedicatedStagePipeline(PipelineBO pipeline, String serviceId, String stage) {
    if (Objects.isNull(pipeline) || PipelineService.isSystemPipeline(pipeline)
        || !Objects.equals(pipeline.getServiceId(), serviceId)) {
      return false;
    }
    if (Objects.equals(pipeline.getStage(), stage)) {
      return true;
    }
    //兼容旧数据：旧逻辑复制到阶段时未写 pipeline.stage，但会记录来源模版
    return StringUtils.isBlank(pipeline.getStage())
        && StringUtils.isNotBlank(pipeline.getTemplateId());
  }

  private List<String> collectServiceStagePipelineIds(String serviceId, String stage,
      PipelineServiceBindingBO existBinding) {
    List<String> pipelineIds = pipelineRepository.getServiceStagePipelines(serviceId, stage).stream()
        .map(PipelineBO::getPipelineId).collect(Collectors.toList());
    if (Objects.nonNull(existBinding) && StringUtils.isNotBlank(existBinding.getPipelineId())
        && !pipelineIds.contains(existBinding.getPipelineId())) {
      PipelineBO bindingPipeline = pipelineRepository.getPipeline(existBinding.getPipelineId());
      if (isDedicatedStagePipeline(bindingPipeline, serviceId, stage)) {
        pipelineIds.add(existBinding.getPipelineId());
      }
    }
    return pipelineIds;
  }

  private boolean saveBinding(String serviceId, String stage, String pipelineId) {
    PipelineServiceBindingBO binding = new PipelineServiceBindingBO();
    binding.setServiceId(serviceId);
    binding.setStage(stage);
    binding.setPipelineId(pipelineId);
    binding.setNodeParams(Collections.emptyList());
    return bindingRepository.saveBinding(binding);
  }

  private PipelineBO buildGlobalPipeline(PipelineTemplateBO template, String stage,
      String pipelineName) {
    PipelineBO pipelineBO = buildStagePipeline(template, stage, pipelineName);
    pipelineBO.setServiceId("");
    pipelineBO.setScope(PipelineBO.SCOPE_SYSTEM);
    return pipelineBO;
  }

  private PipelineBO buildServicePipeline(PipelineTemplateBO template, String serviceId,
      String stage, String pipelineName) {
    PipelineBO pipelineBO = buildStagePipeline(template, stage, pipelineName);
    pipelineBO.setServiceId(serviceId);
    pipelineBO.setScope(PipelineBO.SCOPE_SERVICE);
    return pipelineBO;
  }

  private PipelineBO buildStagePipeline(PipelineTemplateBO template, String stage,
      String pipelineName) {
    PipelineBO pipelineBO = new PipelineBO();
    pipelineBO.setStage(stage);
    pipelineBO.setPipelineName(buildPipelineName(pipelineName, template, stage));
    //阶段流水线只作为业务分类，不参与主流水线的发布队列语义
    pipelineBO.setPipelineType(PipelineType.STAGE.getType());
    pipelineBO.setExecuteType(1);
    pipelineBO.setTemplateId(template.getTemplateId());
    pipelineBO.setTemplateName(template.getTemplateName());
    List<PipelineStageBO> stages = normalizeStages(template.getTemplateId(), template.getStageList());
    PrPipelineValidator.validate(stage, stages, actionRepository);
    pipelineBO.setStageList(stages);
    return pipelineBO;
  }

  private String buildPipelineName(String pipelineName, PipelineTemplateBO template, String stage) {
    if (StringUtils.isNotBlank(pipelineName)) {
      return pipelineName;
    }
    return template.getTemplateName() + "-" + stage;
  }

  /**
   * 预发/生产阶段不允许包含构建/制品上传节点，防止绕过前端提交含 BUILD/ARTIFACT 节点的模版
   */
  private void checkNoBuildNode(String stage, List<PipelineStageBO> stageList) {
    if (!GLOBAL_STAGES.contains(stage) || CollectionUtils.isEmpty(stageList)) {
      return;
    }
    boolean hasBuild = stageList.stream()
        .filter(Objects::nonNull)
        .map(PipelineStageBO::getNodes)
        .filter(Objects::nonNull)
        .flatMap(List::stream)
        .filter(Objects::nonNull)
        .map(PipelineNodeBO::getConfigDetail)
        .filter(Objects::nonNull)
        .map(ConfigDetail::getActionId)
        .filter(StringUtils::isNotBlank)
        .map(actionRepository::getAction)
        .filter(Objects::nonNull)
        .anyMatch(action -> Objects.equals(ExecuteType.BUILD.name(), action.getExecuteType())
            || Objects.equals(ExecuteType.ARTIFACT.name(), action.getExecuteType()));
    if (hasBuild) {
      throw new ApiException(ErrorCode.BUILD_NODE_NOT_ALLOWED_IN_STAGE);
    }
  }

  private String normalizeTemplateStage(String stage) {
    if (StringUtils.isBlank(stage)) {
      return DEFAULT_STAGE;
    }
    String normalized = LEGACY_COMMON_STAGE.equals(stage) ? DEFAULT_STAGE : stage;
    checkStage(normalized, TEMPLATE_STAGES);
    return normalized;
  }

  private void checkStage(String stage, List<String> allowStages) {
    if (StringUtils.isBlank(stage)) {
      return;
    }
    if (!allowStages.contains(stage)) {
      throw new ApiException(ErrorCode.TEMPLATE_STAGE_INVALID);
    }
  }

  /**
   * 深拷贝编排并保证模版内部引用一致：stage.pipelineId / node.pipelineId 指向模版自身，
   * node.stageId 指向所属阶段；缺失的 stageId/nodeId 生成稳定ID；同时清空跨服务失效的资源参数
   */
  private List<PipelineStageBO> normalizeStages(String ownerId, List<PipelineStageBO> stageList) {
    if (CollectionUtils.isEmpty(stageList)) {
      return new ArrayList<>();
    }
    List<PipelineStageBO> stages = ContractJson.readList(ContractJson.write(stageList),
        PipelineStageBO.class);
    stages.forEach(stage -> {
      if (StringUtils.isBlank(stage.getStageId())) {
        stage.setStageId(uniqueIdService.getUniqueId());
      }
      stage.setPipelineId(ownerId);
      if (Objects.isNull(stage.getNodes())) {
        stage.setNodes(new ArrayList<>());
        return;
      }
      stage.getNodes().forEach(node -> {
        if (StringUtils.isBlank(node.getNodeId())) {
          node.setNodeId(uniqueIdService.getUniqueId());
        }
        node.setPipelineId(ownerId);
        node.setStageId(stage.getStageId());
        Optional.ofNullable(node.getConfigDetail())
            .map(ConfigDetail::getParamList).ifPresent(this::removeServiceResourceParams);
      });
    });
    return stages;
  }

  private void removeServiceResourceParams(Map<String, Object> paramList) {
    paramList.remove(TEST_TASK_ID);
    paramList.remove(DEPLOY_ENV_ID);
  }
}
