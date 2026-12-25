package com.zj.pipeline.service;

import com.zj.common.enums.ExecuteType;
import com.zj.contract.model.pipeline.ConfigDetail;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.pipeline.PipelineActionBO;
import com.zj.domain.entity.bo.pipeline.PipelineBO;
import com.zj.domain.entity.bo.pipeline.PipelineNodeBO;
import com.zj.domain.entity.bo.pipeline.PipelineStageBO;
import com.zj.domain.repository.pipeline.IPipelineActionQueryRepository;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang.StringUtils;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 流水线节点校验：制品上传节点仅允许在PR阶段流水线中使用；PR阶段流水线必须同时包含PR审核与合并PR节点。
 *
 * @author guyuelan
 */
public final class PrPipelineValidator {

  private PrPipelineValidator() {
  }

  public static void validate(String stage, List<PipelineStageBO> stageList,
      IPipelineActionQueryRepository actionRepository) {
    Set<String> executeTypes = collectExecuteTypes(stageList, actionRepository);
    if (!PipelineBO.STAGE_PR.equals(stage)) {
      if (executeTypes.contains(ExecuteType.ARTIFACT.name())) {
        throw new ApiException(ErrorCode.ARTIFACT_NODE_NOT_ALLOWED_IN_STAGE);
      }
      return;
    }
    if (CollectionUtils.isEmpty(stageList)) {
      throw new ApiException(ErrorCode.PR_PIPELINE_REQUIRED_NODES);
    }
    if (!executeTypes.contains(ExecuteType.PR_REVIEW.name())
        || !executeTypes.contains(ExecuteType.PR_MERGE.name())) {
      throw new ApiException(ErrorCode.PR_PIPELINE_REQUIRED_NODES);
    }
  }

  private static Set<String> collectExecuteTypes(List<PipelineStageBO> stageList,
      IPipelineActionQueryRepository actionRepository) {
    Set<String> executeTypes = new HashSet<>();
    if (CollectionUtils.isEmpty(stageList)) {
      return executeTypes;
    }
    stageList.stream().filter(Objects::nonNull).map(PipelineStageBO::getNodes)
        .filter(CollectionUtils::isNotEmpty).flatMap(List::stream).filter(Objects::nonNull)
        .map(PipelineNodeBO::getConfigDetail).filter(Objects::nonNull)
        .map(ConfigDetail::getActionId).filter(StringUtils::isNotBlank)
        .map(actionRepository::getAction).filter(Objects::nonNull)
        .map(PipelineActionBO::getExecuteType).filter(StringUtils::isNotBlank)
        .forEach(executeTypes::add);
    return executeTypes;
  }
}
