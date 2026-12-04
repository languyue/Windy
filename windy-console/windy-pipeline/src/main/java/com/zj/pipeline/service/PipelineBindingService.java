package com.zj.pipeline.service;

import com.zj.common.exception.ApiException;
import com.zj.contract.exception.ErrorCode;
import com.zj.domain.entity.bo.pipeline.NodeParamOverride;
import com.zj.domain.entity.bo.pipeline.PipelineBO;
import com.zj.domain.entity.bo.pipeline.PipelineNodeBO;
import com.zj.domain.entity.bo.pipeline.PipelineServiceBindingBO;
import com.zj.domain.entity.bo.pipeline.PipelineStageBO;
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

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 服务阶段绑定与节点参数覆盖。
 *
 * <p>nodeParams 整存整取，保存时过滤掉不属于当前流水线的 stageId / nodeId，
 * 避免流水线编排调整后残留的无效参数影响运行。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Service
public class PipelineBindingService {

  private static final List<String> SERVICE_STAGES = Arrays.asList("dev", "staging", "prod");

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

  public List<PipelineServiceBindingBO> getServiceBindings(String serviceId) {
    List<PipelineServiceBindingBO> bindings = bindingRepository.getServiceBindings(serviceId);
    if (CollectionUtils.isEmpty(bindings)) {
      return Collections.emptyList();
    }
    bindings.forEach(binding -> {
      PipelineBO pipeline = pipelineRepository.getPipeline(binding.getPipelineId());
      if (Objects.nonNull(pipeline)) {
        binding.setPipelineName(pipeline.getPipelineName());
      }
      binding.setNodeParams(filterValidParams(binding.getPipelineId(), binding.getNodeParams()));
    });
    return bindings;
  }

  @Transactional
  public boolean saveBinding(String serviceId, PipelineBindingDto bindingDto) {
    if (!SERVICE_STAGES.contains(bindingDto.getStage())) {
      throw new ApiException(ErrorCode.TEMPLATE_STAGE_INVALID);
    }
    PipelineBO pipeline = pipelineRepository.getPipeline(bindingDto.getPipelineId());
    if (Objects.isNull(pipeline) || !Objects.equals(pipeline.getServiceId(), serviceId)) {
      throw new ApiException(ErrorCode.BINDING_PIPELINE_INVALID);
    }

    List<NodeParamOverride> nodeParams = filterValidParams(bindingDto.getPipelineId(),
        bindingDto.getNodeParams());
    PipelineServiceBindingBO binding = new PipelineServiceBindingBO();
    binding.setServiceId(serviceId);
    binding.setStage(bindingDto.getStage());
    binding.setPipelineId(bindingDto.getPipelineId());
    binding.setNodeParams(nodeParams);
    return bindingRepository.saveBinding(binding);
  }

  /**
   * 过滤不属于当前流水线的参数：stageId 必须存在，nodeId 非空时必须属于该阶段
   */
  private List<NodeParamOverride> filterValidParams(String pipelineId,
      List<NodeParamOverride> nodeParams) {
    if (CollectionUtils.isEmpty(nodeParams)) {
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
        }).collect(Collectors.toList());
    if (validParams.size() != nodeParams.size()) {
      log.warn("ignore invalid node params pipelineId={} origin={} valid={}", pipelineId,
          nodeParams.size(), validParams.size());
    }
    return validParams;
  }
}
