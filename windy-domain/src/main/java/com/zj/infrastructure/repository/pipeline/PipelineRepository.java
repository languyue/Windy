package com.zj.infrastructure.repository.pipeline;

import com.zj.contract.support.json.ContractJson;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.contract.model.pipeline.PipelineConfig;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.pipeline.PipelineBO;
import com.zj.domain.entity.enums.PipelineType;
import com.zj.infrastructure.entity.po.pipeline.Pipeline;
import com.zj.infrastructure.mapper.pipeline.PipelineMapper;
import com.zj.domain.repository.pipeline.IPipelineCommandRepository;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Repository;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * @author guyuelan
 * @since 2023/5/15
 */
@Repository
public class PipelineRepository extends ServiceImpl<PipelineMapper, Pipeline> implements
    IPipelineCommandRepository {

  public boolean updatePipeline(PipelineBO pipelineBO) {
    Long currentTime = System.currentTimeMillis();
    Pipeline pipeline = convertPipeline(pipelineBO);
    pipeline.setUpdateTime(currentTime);
    return update(pipeline, Wrappers.lambdaUpdate(Pipeline.class)
        .eq(Pipeline::getPipelineId, pipeline.getPipelineId()));
  }

  public boolean createPipeline(PipelineBO pipelineBO) {
    Long currentTime = System.currentTimeMillis();
    Pipeline pipeline = convertPipeline(pipelineBO);
    pipeline.setPipelineId(pipeline.getPipelineId());
    pipeline.setPipelineStatus(pipelineBO.getPipelineStatus());
    pipeline.setUpdateTime(currentTime);
    pipeline.setCreateTime(currentTime);
    return save(pipeline);
  }

  public PipelineBO getPipeline(String pipelineId) {
    Pipeline pipeline = getOne(
        Wrappers.<Pipeline>lambdaQuery().eq(Pipeline::getPipelineId, pipelineId));
    return convertPipelineBO(pipeline);
  }

  @Override
  public boolean deletePipeline(String pipelineId) {
    return remove(Wrappers.lambdaQuery(Pipeline.class).eq(Pipeline::getPipelineId, pipelineId));
  }

  @Override
  public List<PipelineBO> getServicePipelines(String serviceId) {
    List<Pipeline> pipelines = list(Wrappers.lambdaQuery(Pipeline.class).eq(Pipeline::getServiceId, serviceId));
    if (CollectionUtils.isEmpty(pipelines)) {
      return Collections.emptyList();
    }
    return pipelines.stream().map(PipelineRepository::convertPipelineBO).collect(Collectors.toList());
  }

  @Override
  public PipelineBO getPublishPipeline(String serviceId) {
    Pipeline pipeline = getOne(Wrappers.<Pipeline>lambdaQuery().eq(Pipeline::getServiceId, serviceId)
        .eq(Pipeline::getPipelineType, PipelineType.PUBLISH.getType()));
    return convertPipelineBO(pipeline);
  }

  @Override
  public List<PipelineBO> getSchedulePipelines() {
    List<Pipeline> pipelines = list(Wrappers.<Pipeline>lambdaQuery()
        .eq(Pipeline::getPipelineType, PipelineType.SCHEDULE.getType()));
    return pipelines.stream().map(PipelineRepository::convertPipelineBO)
            .collect(Collectors.toList());
  }

  @Override
  public PipelineBO getSystemPipeline(String stage) {
    Pipeline pipeline = getOne(Wrappers.<Pipeline>lambdaQuery()
        .eq(Pipeline::getScope, PipelineBO.SCOPE_SYSTEM)
        .eq(Pipeline::getStage, stage)
        .orderByDesc(Pipeline::getUpdateTime).last("limit 1"));
    return convertPipelineBO(pipeline);
  }

  @Override
  public List<PipelineBO> getServiceStagePipelines(String serviceId, String stage) {
    List<Pipeline> pipelines = list(Wrappers.<Pipeline>lambdaQuery()
        .eq(Pipeline::getScope, PipelineBO.SCOPE_SERVICE)
        .eq(Pipeline::getServiceId, serviceId)
        .eq(Pipeline::getStage, stage)
        .orderByDesc(Pipeline::getUpdateTime));
    if (CollectionUtils.isEmpty(pipelines)) {
      return Collections.emptyList();
    }
    return pipelines.stream().map(PipelineRepository::convertPipelineBO).collect(Collectors.toList());
  }

  @Override
  public List<PipelineBO> listDedicatedPipelines(String stage, String serviceId) {
    List<Pipeline> pipelines = list(Wrappers.<Pipeline>lambdaQuery()
        .eq(Pipeline::getScope, PipelineBO.SCOPE_SERVICE)
        .eq(StringUtils.isNotBlank(stage), Pipeline::getStage, stage)
        .eq(StringUtils.isNotBlank(serviceId), Pipeline::getServiceId, serviceId)
        .ne(Pipeline::getServiceId, "")
        .orderByDesc(Pipeline::getUpdateTime));
    if (CollectionUtils.isEmpty(pipelines)) {
      return Collections.emptyList();
    }
    return pipelines.stream().map(PipelineRepository::convertPipelineBO).collect(Collectors.toList());
  }

  private static Pipeline convertPipeline(PipelineBO pipelineBO) {
    Pipeline pipeline = OrikaUtil.convert(pipelineBO, Pipeline.class);
    Optional.ofNullable(pipelineBO.getPipelineConfig()).ifPresent(config ->
            pipeline.setConfig(ContractJson.write(config)));
    return pipeline;
  }

  private static PipelineBO convertPipelineBO(Pipeline pipeline) {
    if (Objects.isNull(pipeline)) {
      return null;
    }
    PipelineBO pipelineBO = OrikaUtil.convert(pipeline, PipelineBO.class);
    pipelineBO.setPipelineConfig(ContractJson.read(pipeline.getConfig(), PipelineConfig.class));
    return pipelineBO;
  }
}
