package com.zj.pipeline.service;

import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.pipeline.NodeParamOverride;
import com.zj.domain.entity.bo.pipeline.PipelineBO;
import com.zj.domain.entity.bo.pipeline.PipelineServiceBindingBO;
import com.zj.domain.repository.pipeline.IPipelineNodeQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineServiceBindingCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineStageQueryRepository;
import com.zj.pipeline.entity.dto.PipelineBindingDto;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 服务阶段绑定与节点参数覆盖。
 *
 * <p>开发阶段绑定服务可关联的流水线；预发/生产阶段仅由系统管理员通过模版应用管理，
 * 绑定只记录应用专用流水线或跟随全局默认流水线，应用负责人不能切换。</p>
 *
 * <p>nodeParams 整存整取，保存时过滤掉不属于当前生效流水线的 stageId / nodeId，
 * 避免流水线编排调整后残留的无效参数影响运行。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Service
public class PipelineBindingService {

  private static final List<String> SERVICE_STAGES = Arrays.asList("dev", "staging", "prod");

  public static final String MODE_SERVICE = "service";

  public static final String MODE_SYSTEM = "system";

  public static final String MODE_DEDICATED = "dedicated";

  private static final String DEFAULT_SCOPE = "inputs";

  private final IPipelineServiceBindingCommandRepository bindingRepository;
  private final IPipelineQueryRepository pipelineRepository;
  private final IPipelineStageQueryRepository pipelineStageRepository;
  private final IPipelineNodeQueryRepository pipelineNodeRepository;

  public PipelineBindingService(IPipelineServiceBindingCommandRepository bindingRepository,
                                IPipelineQueryRepository pipelineRepository,
                                IPipelineStageQueryRepository pipelineStageRepository,
                                IPipelineNodeQueryRepository pipelineNodeRepository) {
    this.bindingRepository = bindingRepository;
    this.pipelineRepository = pipelineRepository;
    this.pipelineStageRepository = pipelineStageRepository;
    this.pipelineNodeRepository = pipelineNodeRepository;
  }

  /**
   * 固定返回 dev/staging/prod 三条绑定：开发阶段不再有「当前使用」的流水线，
   * 绑定只承载各开发流水线的节点参数覆盖；预发/生产为应用专用流水线或全局默认系统流水线
   */
  public List<PipelineServiceBindingBO> getServiceBindings(String serviceId) {
    List<PipelineServiceBindingBO> existBindings = bindingRepository.getServiceBindings(serviceId);
    Map<String, PipelineServiceBindingBO> bindingMap = existBindings.stream()
        .filter(binding -> Objects.nonNull(binding.getStage()))
        .collect(Collectors.toMap(PipelineServiceBindingBO::getStage, binding -> binding,
            (oldValue, newValue) -> newValue));
    List<PipelineServiceBindingBO> result = new ArrayList<>();
    for (String stage : SERVICE_STAGES) {
      PipelineServiceBindingBO existBinding = bindingMap.get(stage);
      List<NodeParamOverride> nodeParams = Objects.isNull(existBinding)
          ? Collections.emptyList() : existBinding.getNodeParams();
      PipelineServiceBindingBO binding = new PipelineServiceBindingBO();
      binding.setServiceId(serviceId);
      binding.setStage(stage);
      if (Objects.equals(PipelineBO.STAGE_DEV, stage)) {
        binding.setMode(MODE_SERVICE);
        binding.setPipelineId("");
        binding.setPipelineName("");
        binding.setNodeParams(filterValidDevParams(serviceId, nodeParams));
      } else {
        BindingResolution resolution = resolveGlobalStageBinding(serviceId, stage, existBinding);
        binding.setMode(resolution.mode);
        binding.setPipelineId(resolution.pipelineId);
        binding.setPipelineName(resolution.pipelineName);
        binding.setNodeParams(filterValidParams(resolution.pipelineId, nodeParams));
      }
      result.add(binding);
    }
    return result;
  }

  @Transactional
  public boolean saveBinding(String serviceId, PipelineBindingDto bindingDto) {
    if (!SERVICE_STAGES.contains(bindingDto.getStage())) {
      throw new ApiException(ErrorCode.TEMPLATE_STAGE_INVALID);
    }
    PipelineServiceBindingBO binding = new PipelineServiceBindingBO();
    binding.setServiceId(serviceId);
    binding.setStage(bindingDto.getStage());
    if (Objects.equals(PipelineBO.STAGE_DEV, bindingDto.getStage())) {
      PipelineBO pipeline = pipelineRepository.getPipeline(bindingDto.getPipelineId());
      if (!isValidStagePipeline(pipeline, serviceId, PipelineBO.STAGE_DEV)) {
        throw new ApiException(ErrorCode.BINDING_PIPELINE_INVALID);
      }
      //开发阶段没有默认流水线：按流水线独立保存参数覆盖，保留其他开发流水线的参数
      PipelineServiceBindingBO existBinding = bindingRepository.getBinding(serviceId,
          bindingDto.getStage());
      List<NodeParamOverride> existParams = Objects.isNull(existBinding)
          ? Collections.emptyList() : filterValidDevParams(serviceId, existBinding.getNodeParams());
      List<NodeParamOverride> mergedParams = new ArrayList<>(existParams.stream()
          .filter(param -> !Objects.equals(param.getPipelineId(), pipeline.getPipelineId()))
          .collect(Collectors.toList()));
      mergedParams.addAll(filterValidParams(pipeline.getPipelineId(), bindingDto.getNodeParams()));
      binding.setPipelineId("");
      binding.setNodeParams(mergedParams);
      return bindingRepository.saveBinding(binding);
    }
    //预发/生产不允许手工切换流水线：已有有效专用流水线则沿用，否则保存为空表示跟随全局默认流水线
    PipelineServiceBindingBO existBinding = bindingRepository.getBinding(serviceId,
        bindingDto.getStage());
    BindingResolution resolution = resolveGlobalStageBinding(serviceId, bindingDto.getStage(),
        existBinding);
    if (StringUtils.isBlank(resolution.pipelineId)) {
      throw new ApiException(ErrorCode.SYSTEM_PIPELINE_NOT_CONFIGURED);
    }
    String resolvedPipelineId = MODE_DEDICATED.equals(resolution.mode) ? resolution.pipelineId : "";
    binding.setPipelineId(resolvedPipelineId);
    binding.setNodeParams(filterValidParams(resolution.pipelineId, bindingDto.getNodeParams()));
    return bindingRepository.saveBinding(binding);
  }

  private BindingResolution resolveGlobalStageBinding(String serviceId, String stage,
      PipelineServiceBindingBO existBinding) {
    if (Objects.nonNull(existBinding) && StringUtils.isNotBlank(existBinding.getPipelineId())) {
      PipelineBO dedicated = pipelineRepository.getPipeline(existBinding.getPipelineId());
      if (isValidStagePipeline(dedicated, serviceId, stage)) {
        return new BindingResolution(MODE_DEDICATED, dedicated.getPipelineId(),
            dedicated.getPipelineName());
      }
    }
    PipelineBO systemPipeline = pipelineRepository.getSystemPipeline(stage);
    if (Objects.nonNull(systemPipeline)) {
      return new BindingResolution(MODE_SYSTEM, systemPipeline.getPipelineId(),
          systemPipeline.getPipelineName());
    }
    return new BindingResolution(MODE_SYSTEM, "", "");
  }

  /**
   * 流水线是否可作为服务指定阶段的有效流水线：非系统流水线、归属当前服务且阶段匹配；
   * 兼容旧数据中未写 stage 的流水线（手工流水线只算开发阶段，模版复制流水线视为阶段流水线）
   */
  private boolean isValidStagePipeline(PipelineBO pipeline, String serviceId, String stage) {
    if (Objects.isNull(pipeline) || PipelineService.isSystemPipeline(pipeline)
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

  /**
   * 过滤不属于当前流水线的参数：stageId 必须存在，nodeId 非空时必须属于该阶段
   */
  private List<NodeParamOverride> filterValidParams(String pipelineId,
      List<NodeParamOverride> nodeParams) {
    if (StringUtils.isBlank(pipelineId) || CollectionUtils.isEmpty(nodeParams)) {
      return Collections.emptyList();
    }
    Set<String> stageIds = new HashSet<>();
    pipelineStageRepository.sortPipelineNodes(pipelineId)
        .forEach(stage -> stageIds.add(stage.getStageId()));
    Map<String, String> nodeStageMap = new HashMap<>();
    pipelineNodeRepository.getPipelineNodes(pipelineId)
        .forEach(node -> nodeStageMap.put(node.getNodeId(), node.getStageId()));

    List<NodeParamOverride> validParams = nodeParams.stream()
        .filter(param -> Objects.nonNull(param) && StringUtils.isNotBlank(param.getKey()))
        .filter(param -> stageIds.contains(param.getStageId()))
        .filter(param -> StringUtils.isBlank(param.getNodeId())
            || Objects.equals(nodeStageMap.get(param.getNodeId()), param.getStageId()))
        .peek(param -> {
          if (StringUtils.isBlank(param.getScope())) {
            param.setScope(DEFAULT_SCOPE);
          }
          param.setPipelineId(pipelineId);
        }).collect(Collectors.toList());
    if (validParams.size() != nodeParams.size()) {
      log.warn("ignore invalid node params pipelineId={} origin={} valid={}", pipelineId,
          nodeParams.size(), validParams.size());
    }
    return validParams;
  }

  /**
   * 开发阶段参数覆盖按流水线隔离：只保留属于本服务开发流水线的参数，并补齐所属 pipelineId
   */
  private List<NodeParamOverride> filterValidDevParams(String serviceId,
      List<NodeParamOverride> nodeParams) {
    if (CollectionUtils.isEmpty(nodeParams)) {
      return Collections.emptyList();
    }
    List<PipelineBO> devPipelines = listDevPipelines(serviceId);
    if (CollectionUtils.isEmpty(devPipelines)) {
      return Collections.emptyList();
    }
    Map<String, String> stagePipelineMap = new HashMap<>();
    Map<String, PipelineBO> pipelineMap = new HashMap<>();
    for (PipelineBO pipeline : devPipelines) {
      pipelineMap.put(pipeline.getPipelineId(), pipeline);
      pipelineStageRepository.sortPipelineNodes(pipeline.getPipelineId())
          .forEach(stage -> stagePipelineMap.put(stage.getStageId(), pipeline.getPipelineId()));
    }
    Map<String, List<NodeParamOverride>> grouped = new HashMap<>();
    nodeParams.stream().filter(param -> Objects.nonNull(param)
        && StringUtils.isNotBlank(param.getKey())).forEach(param -> {
      String pipelineId = param.getPipelineId();
      if (StringUtils.isBlank(pipelineId)) {
        pipelineId = stagePipelineMap.get(param.getStageId());
      }
      if (StringUtils.isBlank(pipelineId) || !pipelineMap.containsKey(pipelineId)) {
        return;
      }
      param.setPipelineId(pipelineId);
      grouped.computeIfAbsent(pipelineId, key -> new ArrayList<>()).add(param);
    });
    List<NodeParamOverride> validParams = new ArrayList<>();
    grouped.forEach((pipelineId, params) -> validParams.addAll(filterValidParams(pipelineId, params)));
    return validParams;
  }

  /**
   * 服务下的开发流水线：阶段为 dev 的流水线，兼容 stage 为空的手工流水线
   */
  private List<PipelineBO> listDevPipelines(String serviceId) {
    return pipelineRepository.getServicePipelines(serviceId).stream()
        .filter(pipeline -> !PipelineService.isSystemPipeline(pipeline))
        .filter(pipeline -> StringUtils.isBlank(pipeline.getStage())
            || Objects.equals(PipelineBO.STAGE_DEV, pipeline.getStage()))
        .collect(Collectors.toList());
  }

  private static class BindingResolution {
    private final String mode;
    private final String pipelineId;
    private final String pipelineName;

    private BindingResolution(String mode, String pipelineId, String pipelineName) {
      this.mode = mode;
      this.pipelineId = pipelineId;
      this.pipelineName = pipelineName;
    }
  }
}
