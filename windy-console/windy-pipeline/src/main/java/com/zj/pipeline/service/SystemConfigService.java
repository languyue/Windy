package com.zj.pipeline.service;

import com.zj.contract.interaction.git.GitAccessInfo;
import com.zj.contract.interaction.metric.MetricThresholdView;
import com.zj.contract.rpc.IClientInvoker;
import com.zj.contract.rpc.IMasterApi;
import com.zj.common.id.UniqueIdService;
import com.zj.contract.model.rpc.ClientCollectDto;
import com.zj.contract.model.rpc.MasterCollectDto;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.pipeline.SystemConfigBO;
import com.zj.domain.entity.vo.DefaultPipelineVo;
import com.zj.domain.entity.vo.ImageRepositoryVo;
import com.zj.domain.entity.vo.GenerateMavenConfigDto;
import com.zj.domain.repository.pipeline.ISystemConfigCommandRepository;
import com.zj.pipeline.entity.dto.SystemMonitorDto;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class SystemConfigService {

  /**
   * 监控聚合并行加载器：client / master 两路拉取互不依赖，并行执行避免串行叠加超时
   */
  private static final ExecutorService MONITOR_LOADER = Executors.newCachedThreadPool(runnable -> {
    Thread thread = new Thread(runnable, "system-monitor-loader");
    thread.setDaemon(true);
    return thread;
  });

  private final ISystemConfigCommandRepository systemConfigRepository;
  private final UniqueIdService uniqueIdService;
  private final IMasterApi masterInvoker;
  private final IClientInvoker clientInvoker;

  public SystemConfigService(ISystemConfigCommandRepository systemConfigRepository,
                             UniqueIdService uniqueIdService, IMasterApi masterInvoker, IClientInvoker clientInvoker) {
    this.systemConfigRepository = systemConfigRepository;
    this.uniqueIdService = uniqueIdService;
    this.masterInvoker = masterInvoker;
    this.clientInvoker = clientInvoker;
  }


  public List<SystemConfigBO> listSystemConfigs() {
    return systemConfigRepository.getAllConfigs();
  }

  public String createSystemConfig(SystemConfigBO systemConfigBO) {
    systemConfigBO.setConfigId(uniqueIdService.getUniqueId());
    return systemConfigRepository.saveConfig(systemConfigBO) ? systemConfigBO.getConfigId()
        : null;
  }

  public Boolean updateSystemConfig(SystemConfigBO systemConfig) {
    return systemConfigRepository.updateConfig(systemConfig);
  }

  public Boolean deleteSystemConfig(String configId) {
    return systemConfigRepository.deleteConfig(configId);
  }

  public SystemConfigBO getSystemConfig(String configId) {
    return systemConfigRepository.getSystemConfig(configId);
  }

  public SystemMonitorDto getSystemMonitor() {
    SystemMonitorDto systemMonitorDto = new SystemMonitorDto();
    CompletableFuture<List<ClientCollectDto>> clientFuture = CompletableFuture
        .supplyAsync(this::safeClientMonitor, MONITOR_LOADER);
    CompletableFuture<List<MasterCollectDto>> masterFuture = CompletableFuture
        .supplyAsync(this::safeMasterMonitor, MONITOR_LOADER);
    systemMonitorDto.setClients(awaitMonitor(clientFuture));
    systemMonitorDto.setMasters(awaitMonitor(masterFuture));
    systemMonitorDto.setCollectedEpochMs(System.currentTimeMillis());
    return systemMonitorDto;
  }

  private List<ClientCollectDto> safeClientMonitor() {
    try {
      List<ClientCollectDto> clients = clientInvoker.requestClientMonitor();
      return Objects.isNull(clients) ? Collections.emptyList() : clients;
    } catch (Exception e) {
      log.warn("request client monitor failed", e);
      return Collections.emptyList();
    }
  }

  private List<MasterCollectDto> safeMasterMonitor() {
    try {
      List<MasterCollectDto> masters = masterInvoker.requestMasterMonitor();
      return Objects.isNull(masters) ? Collections.emptyList() : masters;
    } catch (Exception e) {
      log.warn("request master monitor failed", e);
      return Collections.emptyList();
    }
  }

  private <T> List<T> awaitMonitor(CompletableFuture<List<T>> future) {
    try {
      //适配器内部单实例超时 5 秒，这里留足余量兜底，异常时降级为空列表
      return future.get(15, TimeUnit.SECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return Collections.emptyList();
    } catch (Exception e) {
      log.warn("await monitor result failed", e);
      return Collections.emptyList();
    }
  }

  public GitAccessInfo getGitConfig() {
    return systemConfigRepository.getGitAccess();
  }

  public boolean updateGitConfig(GitAccessInfo gitAccessInfo) {
    return systemConfigRepository.updateGitAccess(gitAccessInfo);
  }

  public ImageRepositoryVo getImageRepository() {
    return systemConfigRepository.getImageRepository();
  }

  public boolean updateRepository(ImageRepositoryVo repository) {
    return systemConfigRepository.updateImageRepository(repository);
  }

  public DefaultPipelineVo getDefaultPipeline() {
    return systemConfigRepository.getDefaultPipeline();
  }

  public Boolean updateMavenConfig(GenerateMavenConfigDto mavenConfig) {
    return systemConfigRepository.updateMavenConfig(mavenConfig);
  }

  public GenerateMavenConfigDto getMavenConfig() {
    return systemConfigRepository.getMavenConfig();
  }

  public MetricThresholdView getMetricThreshold() {
    return systemConfigRepository.getMetricThreshold();
  }

  public boolean updateMetricThreshold(MetricThresholdView metricThreshold) {
    validateMetricThreshold(metricThreshold);
    return systemConfigRepository.updateMetricThreshold(metricThreshold);
  }

  private void validateMetricThreshold(MetricThresholdView metricThreshold) {
    if (Objects.isNull(metricThreshold)) {
      throw new ApiException(ErrorCode.PARAM_VALIDATE_ERROR, "效能指标阈值配置不能为空");
    }
    List<String> invalidFields = new ArrayList<>();
    if (isInvalidThreshold(metricThreshold.getLeadTimeMax())) {
      invalidFields.add("前置时间上限");
    }
    if (isInvalidThreshold(metricThreshold.getCycleTimeMax())) {
      invalidFields.add("交付周期上限");
    }
    if (isInvalidThreshold(metricThreshold.getDeployFrequencyMin())) {
      invalidFields.add("部署频率下限");
    }
    if (isInvalidThreshold(metricThreshold.getChangeFailureRateMax())) {
      invalidFields.add("变更失败率上限");
    }
    if (isInvalidThreshold(metricThreshold.getMttrMax())) {
      invalidFields.add("平均恢复时间上限");
    }
    if (!invalidFields.isEmpty()) {
      throw new ApiException(ErrorCode.PARAM_VALIDATE_ERROR,
          "阈值必须为非负数字：" + String.join("、", invalidFields));
    }
  }

  private boolean isInvalidThreshold(Double value) {
    return Objects.isNull(value) || Double.isNaN(value) || Double.isInfinite(value) || value < 0;
  }

  public String createPushSecret() {
    return uniqueIdService.getUniqueId();
  }
}
