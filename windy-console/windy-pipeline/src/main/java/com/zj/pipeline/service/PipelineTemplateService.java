package com.zj.pipeline.service;

import com.zj.common.adapter.auth.IAuthService;
import com.zj.common.adapter.uuid.UniqueIdService;
import com.zj.common.exception.ApiException;
import com.zj.contract.exception.ErrorCode;
import com.zj.contract.json.ContractJson;
import com.zj.contract.pipeline.ConfigDetail;
import com.zj.contract.rpc.PageSize;
import com.zj.domain.entity.bo.pipeline.PipelineBO;
import com.zj.domain.entity.bo.pipeline.PipelineServiceBindingBO;
import com.zj.domain.entity.bo.pipeline.PipelineStageBO;
import com.zj.domain.entity.bo.pipeline.PipelineTemplateBO;
import com.zj.domain.entity.bo.service.MicroserviceBO;
import com.zj.domain.entity.enums.PipelineType;
import com.zj.domain.repository.pipeline.IPipelineServiceBindingCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineTemplateCommandRepository;
import com.zj.domain.repository.service.IMicroServiceQueryRepository;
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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * 流水线模版管理。
 *
 * <p>模版是编排快照，复制到服务时深拷贝并重新生成 stageId / nodeId；服务级参数以服务自己的
 * stageId 定位，因此重新复制同阶段会清空旧参数。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Service
public class PipelineTemplateService {

  /**
   * 模版允许的适用阶段，common 表示不限阶段
   */
  private static final List<String> TEMPLATE_STAGES = Arrays.asList("dev", "staging", "prod", "common");

  /**
   * 服务绑定的阶段，不含 common
   */
  private static final List<String> SERVICE_STAGES = Arrays.asList("dev", "staging", "prod");

  private static final String DEFAULT_STAGE = "common";

  private static final String COMMON_STAGE = "common";

  /**
   * 跨服务复制后必然失效的资源参数，复制时置空
   */
  private static final String TEST_TASK_ID = "taskId";

  private static final String DEPLOY_ENV_ID = "envId";

  private final IPipelineTemplateCommandRepository templateRepository;
  private final IPipelineServiceBindingCommandRepository bindingRepository;
  private final IMicroServiceQueryRepository serviceRepository;
  private final PipelineService pipelineService;
  private final UniqueIdService uniqueIdService;
  private final IAuthService authService;

  public PipelineTemplateService(IPipelineTemplateCommandRepository templateRepository,
                                 IPipelineServiceBindingCommandRepository bindingRepository,
                                 IMicroServiceQueryRepository serviceRepository,
                                 PipelineService pipelineService, UniqueIdService uniqueIdService,
                                 IAuthService authService) {
    this.templateRepository = templateRepository;
    this.bindingRepository = bindingRepository;
    this.serviceRepository = serviceRepository;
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
    return template;
  }

  public String createTemplate(PipelineTemplateDto templateDto) {
    checkStage(templateDto.getStage(), TEMPLATE_STAGES);
    PipelineTemplateBO template = new PipelineTemplateBO();
    template.setTemplateId(uniqueIdService.getUniqueId());
    template.setTemplateName(templateDto.getTemplateName());
    template.setStage(StringUtils.isBlank(templateDto.getStage()) ? DEFAULT_STAGE
        : templateDto.getStage());
    template.setDescription(templateDto.getDescription());
    template.setStageList(normalizeStages(templateDto.getStageList()));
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
    checkStage(templateDto.getStage(), TEMPLATE_STAGES);
    PipelineTemplateBO existTemplate = getTemplate(templateDto.getTemplateId());
    existTemplate.setTemplateName(templateDto.getTemplateName());
    existTemplate.setStage(StringUtils.isBlank(templateDto.getStage()) ? DEFAULT_STAGE
        : templateDto.getStage());
    existTemplate.setDescription(templateDto.getDescription());
    existTemplate.setStageList(normalizeStages(templateDto.getStageList()));
    return templateRepository.updateTemplate(existTemplate);
  }

  public boolean deleteTemplate(String templateId) {
    getTemplate(templateId);
    return templateRepository.deleteTemplate(templateId);
  }

  /**
   * 复制模版到服务，生成该服务在指定阶段使用的流水线
   */
  @Transactional
  public String copyTemplate(String templateId, PipelineTemplateCopyDto copyDto) {
    if (StringUtils.isBlank(copyDto.getStage())) {
      throw new ApiException(ErrorCode.TEMPLATE_STAGE_INVALID);
    }
    PipelineTemplateBO template = getTemplate(templateId);
    checkStage(copyDto.getStage(), SERVICE_STAGES);
    MicroserviceBO service = serviceRepository.queryServiceDetail(copyDto.getServiceId());
    if (Objects.isNull(service)) {
      throw new ApiException(ErrorCode.NOT_FOUND_SERVICE);
    }

    PipelineBO pipelineBO = new PipelineBO();
    pipelineBO.setServiceId(copyDto.getServiceId());
    pipelineBO.setPipelineName(buildPipelineName(copyDto.getPipelineName(), template,
        copyDto.getStage()));
    //阶段流水线只作为业务分类，不参与主流水线的发布队列语义
    pipelineBO.setPipelineType(PipelineType.STAGE.getType());
    pipelineBO.setExecuteType(1);
    pipelineBO.setTemplateId(template.getTemplateId());
    pipelineBO.setTemplateName(template.getTemplateName());
    pipelineBO.setStageList(normalizeStages(template.getStageList()));
    String pipelineId = pipelineService.createPipelineFromTemplate(pipelineBO);

    PipelineServiceBindingBO binding = new PipelineServiceBindingBO();
    binding.setServiceId(copyDto.getServiceId());
    binding.setStage(copyDto.getStage());
    binding.setPipelineId(pipelineId);
    //重新复制同阶段时节点参数指向的是旧流水线的 stageId / nodeId，必须清空
    binding.setNodeParams(Collections.emptyList());
    bindingRepository.saveBinding(binding);
    templateRepository.increaseCopyCount(templateId);
    log.info("copy template templateId={} serviceId={} stage={} pipelineId={}", templateId,
        copyDto.getServiceId(), copyDto.getStage(), pipelineId);
    return pipelineId;
  }

  private String buildPipelineName(String pipelineName, PipelineTemplateBO template, String stage) {
    if (StringUtils.isNotBlank(pipelineName)) {
      return pipelineName;
    }
    if (Objects.equals(stage, COMMON_STAGE)) {
      return template.getTemplateName();
    }
    return template.getTemplateName() + "-" + stage;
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
   * 深拷贝编排，避免模版对象与流水线对象共享引用；同时清空跨服务失效的资源参数
   */
  private List<PipelineStageBO> normalizeStages(List<PipelineStageBO> stageList) {
    if (CollectionUtils.isEmpty(stageList)) {
      return new ArrayList<>();
    }
    List<PipelineStageBO> stages = ContractJson.readList(ContractJson.write(stageList),
        PipelineStageBO.class);
    stages.forEach(stage -> {
      if (Objects.isNull(stage.getNodes())) {
        stage.setNodes(new ArrayList<>());
        return;
      }
      stage.getNodes().forEach(node -> Optional.ofNullable(node.getConfigDetail())
          .map(ConfigDetail::getParamList).ifPresent(this::removeServiceResourceParams));
    });
    return stages;
  }

  private void removeServiceResourceParams(Map<String, Object> paramList) {
    paramList.remove(TEST_TASK_ID);
    paramList.remove(DEPLOY_ENV_ID);
  }
}
