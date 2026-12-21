package com.zj.infrastructure.repository.pipeline;

import com.fasterxml.jackson.core.type.TypeReference;
import com.zj.contract.support.json.ContractJson;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.contract.model.pipeline.PipelineConfig;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.pipeline.PipelineBO;
import com.zj.domain.entity.bo.pipeline.PipelineHistoryBO;
import com.zj.domain.entity.bo.pipeline.PipelineStageSnapshot;
import com.zj.infrastructure.entity.po.pipeline.PipelineHistory;
import com.zj.infrastructure.mapper.pipeline.PipelineHistoryMapper;
import com.zj.domain.repository.pipeline.IPipelineHistoryCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineCommandRepository;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Repository;
import org.springframework.util.CollectionUtils;

/**
 * @author guyuelan
 * @since 2023/5/15
 */
@Repository
public class PipelineHistoryRepository extends
    ServiceImpl<PipelineHistoryMapper, PipelineHistory> implements IPipelineHistoryCommandRepository {

  public static final String LAST_SQL = "limit 1";

  private final IPipelineCommandRepository pipelineRepository;

  public PipelineHistoryRepository(IPipelineCommandRepository pipelineRepository) {
    this.pipelineRepository = pipelineRepository;
  }

  @Override
  public PipelineHistoryBO getPipelineHistory(String historyId) {
    PipelineHistory pipelineHistory = getOne(
        Wrappers.lambdaQuery(PipelineHistory.class).eq(PipelineHistory::getHistoryId, historyId));
    if (Objects.isNull(pipelineHistory)) {
      return null;
    }

    return cenvertPipelineHistoryBO(pipelineHistory);
  }

  @Override
  public boolean createPipelineHistory(PipelineHistoryBO pipelineHistoryBO) {
    PipelineHistory history = convertPipelineHistory(pipelineHistoryBO);
    history.setCreateTime(System.currentTimeMillis());
    history.setUpdateTime(System.currentTimeMillis());
    return save(history);
  }

  @Override
  public List<PipelineHistoryBO> listPipelineHistories(String pipelineId) {
    PipelineBO pipeline = pipelineRepository.getPipeline(pipelineId);
    if (Objects.isNull(pipeline)) {
      throw new ApiException(ErrorCode.NOT_FOUND_PIPELINE);
    }

    List<PipelineHistory> pipelineHistories = list(Wrappers.lambdaQuery(PipelineHistory.class)
            .eq(PipelineHistory::getPipelineId, pipelineId)
            .orderByDesc(PipelineHistory::getCreateTime).last("limit 10"));
    if (CollectionUtils.isEmpty(pipelineHistories)) {
      return Collections.emptyList();
    }

    return pipelineHistories.stream()
        .map(PipelineHistoryRepository::cenvertPipelineHistoryBO)
        .collect(Collectors.toList());
  }

  @Override
  public PageSize<PipelineHistoryBO> listPipelineHistories(String pipelineId, String serviceId,
      String branch, Integer pipelineStatus, String artifactVersion, int page, int size) {
    IPage<PipelineHistory> historyPage = page(new Page<>(page, size),
        Wrappers.lambdaQuery(PipelineHistory.class)
            .eq(PipelineHistory::getPipelineId, pipelineId)
            .eq(StringUtils.isNotBlank(serviceId), PipelineHistory::getServiceId, serviceId)
            .like(StringUtils.isNotBlank(branch), PipelineHistory::getBranch, branch)
            .like(StringUtils.isNotBlank(artifactVersion), PipelineHistory::getArtifactVersion,
                artifactVersion)
            .eq(Objects.nonNull(pipelineStatus), PipelineHistory::getPipelineStatus, pipelineStatus)
            .orderByDesc(PipelineHistory::getCreateTime));
    PageSize<PipelineHistoryBO> pageSize = new PageSize<>();
    pageSize.setTotal(historyPage.getTotal());
    pageSize.setData(historyPage.getRecords().stream()
        .map(PipelineHistoryRepository::cenvertPipelineHistoryBO).collect(Collectors.toList()));
    return pageSize;
  }

  @Override
  public PageSize<PipelineHistoryBO> listHistoriesByServiceStage(String serviceId, String stage,
      String branch, Integer pipelineStatus, String artifactVersion, int page, int size) {
    LambdaQueryWrapper<PipelineHistory> query = Wrappers.lambdaQuery(PipelineHistory.class)
        .eq(PipelineHistory::getServiceId, serviceId)
        .like(StringUtils.isNotBlank(branch), PipelineHistory::getBranch, branch)
        .like(StringUtils.isNotBlank(artifactVersion), PipelineHistory::getArtifactVersion,
            artifactVersion)
        .eq(Objects.nonNull(pipelineStatus), PipelineHistory::getPipelineStatus, pipelineStatus)
        .orderByDesc(PipelineHistory::getCreateTime);
    if (StringUtils.isNotBlank(stage)) {
      if (PipelineBO.STAGE_DEV.equals(stage)) {
        //手工创建的开发流水线 stage 为空，归入开发阶段
        query.and(wrapper -> wrapper.eq(PipelineHistory::getStage, PipelineBO.STAGE_DEV)
            .or().isNull(PipelineHistory::getStage));
      } else {
        query.eq(PipelineHistory::getStage, stage);
      }
    }
    IPage<PipelineHistory> historyPage = page(new Page<>(page, size), query);
    PageSize<PipelineHistoryBO> pageSize = new PageSize<>();
    pageSize.setTotal(historyPage.getTotal());
    pageSize.setData(historyPage.getRecords().stream()
        .map(PipelineHistoryRepository::cenvertPipelineHistoryBO).collect(Collectors.toList()));
    return pageSize;
  }

  @Override
  public PipelineHistoryBO getLatestPipelineHistory(String pipelineId) {
    return getLatestPipelineHistory(pipelineId, null);
  }

  @Override
  public PipelineHistoryBO getLatestPipelineHistory(String pipelineId, String serviceId) {
    PipelineHistory pipelineHistory = getOne(
        Wrappers.lambdaQuery(PipelineHistory.class).eq(PipelineHistory::getPipelineId, pipelineId)
            .eq(StringUtils.isNotBlank(serviceId), PipelineHistory::getServiceId, serviceId)
            .orderByDesc(PipelineHistory::getCreateTime).last(LAST_SQL));
    if (Objects.isNull(pipelineHistory)) {
      return null;
    }

    return cenvertPipelineHistoryBO(pipelineHistory);
  }

  @Override
  public boolean updateStatus(String historyId, ProcessStatus processStatus) {
    PipelineHistory existHistory = getOne(Wrappers.lambdaQuery(PipelineHistory.class)
        .eq(PipelineHistory::getHistoryId, historyId));
    PipelineHistory pipelineHistory = new PipelineHistory();
    pipelineHistory.setHistoryId(historyId);
    pipelineHistory.setPipelineStatus(processStatus.getType());
    long currentTime = System.currentTimeMillis();
    pipelineHistory.setUpdateTime(currentTime);
    //只在第一次进入终态时写入结束时间与耗时，重复收尾不放大耗时
    if (Objects.nonNull(existHistory) && Objects.isNull(existHistory.getEndTime())
        && ProcessStatus.isCompleteStatus(processStatus.getType())) {
      pipelineHistory.setEndTime(currentTime);
      Optional.ofNullable(existHistory.getStartTime())
          .ifPresent(startTime -> pipelineHistory.setDuration(currentTime - startTime));
    }
    return update(pipelineHistory,
        Wrappers.lambdaUpdate(PipelineHistory.class).eq(PipelineHistory::getHistoryId, historyId));
  }

  @Override
  public boolean reopenForRetry(String historyId) {
    LambdaUpdateWrapper<PipelineHistory> wrapper = Wrappers.lambdaUpdate(PipelineHistory.class)
        .set(PipelineHistory::getPipelineStatus, ProcessStatus.RUNNING.getType())
        .set(PipelineHistory::getEndTime, null)
        .set(PipelineHistory::getDuration, null)
        .set(PipelineHistory::getUpdateTime, System.currentTimeMillis())
        .eq(PipelineHistory::getHistoryId, historyId)
        .in(PipelineHistory::getPipelineStatus, ProcessStatus.FAIL.getType(),
            ProcessStatus.TIMEOUT.getType());
    return baseMapper.update(null, wrapper) > 0;
  }

  @Override
  public boolean updateStageSnapshot(String historyId,
      List<PipelineStageSnapshot> stageSnapshots) {
    if (StringUtils.isBlank(historyId)) {
      return false;
    }
    PipelineHistory pipelineHistory = new PipelineHistory();
    pipelineHistory.setStageSnapshot(ContractJson.write(stageSnapshots));
    pipelineHistory.setUpdateTime(System.currentTimeMillis());
    return update(pipelineHistory,
        Wrappers.lambdaUpdate(PipelineHistory.class).eq(PipelineHistory::getHistoryId, historyId));
  }

  @Override
  public boolean updateCurrentStage(String historyId, String stageId) {
    PipelineHistory pipelineHistory = new PipelineHistory();
    pipelineHistory.setCurrentStageId(stageId);
    pipelineHistory.setUpdateTime(System.currentTimeMillis());
    return update(pipelineHistory,
        Wrappers.lambdaUpdate(PipelineHistory.class).eq(PipelineHistory::getHistoryId, historyId));
  }

  @Override
  public boolean updateArtifact(String historyId, String artifactId, String artifactVersion,
      String artifactType, String artifactDigest) {
    PipelineHistory pipelineHistory = new PipelineHistory();
    pipelineHistory.setArtifactId(artifactId);
    pipelineHistory.setArtifactVersion(artifactVersion);
    pipelineHistory.setArtifactType(artifactType);
    pipelineHistory.setArtifactDigest(artifactDigest);
    pipelineHistory.setUpdateTime(System.currentTimeMillis());
    return update(pipelineHistory,
        Wrappers.lambdaUpdate(PipelineHistory.class).eq(PipelineHistory::getHistoryId, historyId));
  }

  private static PipelineHistoryBO cenvertPipelineHistoryBO(PipelineHistory pipelineHistory) {
    PipelineHistoryBO pipelineHistoryBO = OrikaUtil.convert(pipelineHistory, PipelineHistoryBO.class);
    pipelineHistoryBO.setPipelineConfig(ContractJson.read(pipelineHistory.getConfig(), PipelineConfig.class));
    Optional.ofNullable(pipelineHistory.getStageSnapshot()).filter(StringUtils::isNotBlank)
        .ifPresent(snapshot -> pipelineHistoryBO.setStageSnapshots(ContractJson.read(snapshot,
            new TypeReference<List<PipelineStageSnapshot>>() {
            })));
    return pipelineHistoryBO;
  }

  private static PipelineHistory convertPipelineHistory(PipelineHistoryBO pipelineHistoryBO) {
    PipelineHistory pipelineHistory = OrikaUtil.convert(pipelineHistoryBO, PipelineHistory.class);
    Optional.ofNullable(pipelineHistoryBO.getPipelineConfig()).ifPresent(config ->
            pipelineHistory.setConfig(ContractJson.write(config)));
    Optional.ofNullable(pipelineHistoryBO.getStageSnapshots()).ifPresent(snapshots ->
            pipelineHistory.setStageSnapshot(ContractJson.write(snapshots)));
    return pipelineHistory;
  }

  @Override
  public List<PipelineHistoryBO> getOldPipelineHistory(long queryTime) {
    List<PipelineHistory> pipelineHistories = list(Wrappers.lambdaQuery(PipelineHistory.class).le(PipelineHistory::getCreateTime, queryTime));
    return OrikaUtil.convertList(pipelineHistories, PipelineHistoryBO.class);
  }

  @Override
  public List<PipelineHistoryBO> listHistoriesBetween(long startTime, long endTime) {
    List<PipelineHistory> pipelineHistories = list(Wrappers.lambdaQuery(PipelineHistory.class)
        .ge(PipelineHistory::getCreateTime, startTime)
        .lt(PipelineHistory::getCreateTime, endTime));
    if (CollectionUtils.isEmpty(pipelineHistories)) {
      return Collections.emptyList();
    }
    return OrikaUtil.convertList(pipelineHistories, PipelineHistoryBO.class);
  }

  @Override
  public boolean deleteByHistoryId(String historyId) {
    return remove(Wrappers.lambdaQuery(PipelineHistory.class).eq(PipelineHistory::getHistoryId, historyId));
  }

  @Override
  public boolean deleteByPipelineId(String pipelineId) {
    return remove(Wrappers.lambdaQuery(PipelineHistory.class).eq(PipelineHistory::getPipelineId, pipelineId));
  }
}
