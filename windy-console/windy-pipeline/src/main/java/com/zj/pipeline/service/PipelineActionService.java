package com.zj.pipeline.service;

import com.zj.contract.model.pipeline.ActionDefinition;
import com.zj.contract.model.rpc.PageSize;
import com.zj.common.id.UniqueIdService;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.pipeline.PipelineActionBO;
import com.zj.domain.repository.pipeline.IPipelineActionCommandRepository;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Service;

/**
 * @author guyuelan
 * @since 2023/3/27
 */
@Service
public class PipelineActionService {

  private final UniqueIdService uniqueIdService;
  private final IPipelineActionCommandRepository pipelineActionRepository;
  private final ActionDefinitionValidator definitionValidator;

  public PipelineActionService(UniqueIdService uniqueIdService,
      IPipelineActionCommandRepository pipelineActionRepository,
      ActionDefinitionValidator definitionValidator) {
    this.uniqueIdService = uniqueIdService;
    this.pipelineActionRepository = pipelineActionRepository;
    this.definitionValidator = definitionValidator;
  }

  public String createAction(PipelineActionBO actionDto) {
    validateDefinition(actionDto);
    actionDto.setActionId(uniqueIdService.getUniqueId());
    Boolean saved = pipelineActionRepository.createAction(actionDto);
    return Boolean.TRUE.equals(saved) ? actionDto.getActionId() : null;
  }

  public PipelineActionBO getAction(String actionId) {
    return pipelineActionRepository.getAction(actionId);
  }

  public Boolean updateAction(PipelineActionBO actionDto) {
    validateDefinition(actionDto);
    return pipelineActionRepository.updateAction(actionDto);
  }

  /**
   * v2 定义提交时先校验环境、凭据引用与命名冲突，并标记定义版本
   */
  private void validateDefinition(PipelineActionBO actionDto) {
    if (Objects.isNull(actionDto)) {
      throw new ApiException(ErrorCode.ACTION_DEFINITION_INVALID, "Action 信息不能为空");
    }
    ActionDefinition definition = actionDto.getDefinition();
    if (Objects.nonNull(definition)) {
      definitionValidator.validate(definition);
      actionDto.setDefinitionVersion(2);
    }
  }

  public Boolean actionsBindNode(String nodeId, List<String> actionIds) {
    return pipelineActionRepository.actionsBindNode(nodeId, actionIds);
  }

  public Boolean deleteAction(String actionId) {
    return pipelineActionRepository.deleteAction(actionId);
  }

  public PageSize<PipelineActionBO> getActions(Integer page, Integer size, String name) {
    return pipelineActionRepository.getActions(page, size, name);
  }

  public List<PipelineActionBO> getActionsByNodeId(String nodeId) {
    return pipelineActionRepository.getActionsByNodeId(nodeId);
  }

  public boolean batchDelete(List<String> removeList) {
    return pipelineActionRepository.batchDelete(removeList);
  }
}
