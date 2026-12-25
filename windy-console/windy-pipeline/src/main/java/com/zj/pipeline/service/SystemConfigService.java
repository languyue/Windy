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
import com.zj.pipeline.entity.dto.MavenConfigProbeResult;
import com.zj.pipeline.entity.dto.SystemMonitorDto;
import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLException;
import lombok.extern.slf4j.Slf4j;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.apache.commons.lang.StringUtils;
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

  /**
   * 制品仓库配置探测客户端：短超时，避免地址不可达时阻塞保存页面
   */
  private final OkHttpClient mavenProbeClient = new OkHttpClient.Builder()
      .connectTimeout(5, TimeUnit.SECONDS)
      .readTimeout(8, TimeUnit.SECONDS)
      .callTimeout(10, TimeUnit.SECONDS)
      .build();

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

  /**
   * 探测制品（Maven）仓库配置：使用配置的地址与凭据访问仓库根路径，校验连通性与账号有效性
   */
  public MavenConfigProbeResult probeMavenConfig(GenerateMavenConfigDto mavenConfig) {
    if (Objects.isNull(mavenConfig) || StringUtils.isBlank(mavenConfig.getMavenUrl())
        || StringUtils.isBlank(mavenConfig.getUserName())
        || StringUtils.isBlank(mavenConfig.getPassword())) {
      return MavenConfigProbeResult.fail("请先完整填写 Release 仓库地址、用户名和密码", null);
    }
    String releaseUrl = mavenConfig.getMavenUrl().trim();
    MavenConfigProbeResult releaseResult = probeRepository("Release", releaseUrl,
        mavenConfig.getUserName(), mavenConfig.getPassword());
    if (!releaseResult.isSuccess()) {
      return releaseResult;
    }
    String snapshotUrl = StringUtils.trimToEmpty(mavenConfig.getSnapshotUrl());
    if (StringUtils.isBlank(snapshotUrl)
        || normalizeProbeUrl(snapshotUrl).equals(normalizeProbeUrl(releaseUrl))) {
      return MavenConfigProbeResult.ok(
          releaseResult.getMessage()
              + "；未单独配置 Snapshot 地址，快照版本将回退上传到 Release 仓库（仅当仓库允许 SNAPSHOT 版本时可用）",
          releaseResult.getStatusCode());
    }
    MavenConfigProbeResult snapshotResult = probeRepository("Snapshot", snapshotUrl,
        mavenConfig.getUserName(), mavenConfig.getPassword());
    if (!snapshotResult.isSuccess()) {
      return snapshotResult;
    }
    return MavenConfigProbeResult.ok(
        "Release 与 Snapshot 仓库均连接成功（HTTP " + releaseResult.getStatusCode()
            + " / " + snapshotResult.getStatusCode() + "），仓库地址与凭据校验通过",
        snapshotResult.getStatusCode());
  }

  private MavenConfigProbeResult probeRepository(String label, String mavenUrl,
      String userName, String password) {
    HttpUrl httpUrl = HttpUrl.parse(normalizeProbeUrl(mavenUrl));
    if (Objects.isNull(httpUrl)) {
      return MavenConfigProbeResult.fail(
          label + " 仓库地址格式不正确，请填写 http:// 或 https:// 开头的完整地址", null);
    }
    if ("/".equals(httpUrl.encodedPath())) {
      return MavenConfigProbeResult.fail(
          label + " 仓库地址需包含具体仓库路径，例如 http://host:8081/repository/maven-releases/", null);
    }
    String credential = Base64.getEncoder().encodeToString(
        (userName + ":" + password).getBytes(StandardCharsets.UTF_8));
    Request request = new Request.Builder()
        .url(httpUrl)
        .header("Authorization", "Basic " + credential)
        .get()
        .build();
    try (Response response = mavenProbeClient.newCall(request).execute()) {
      int statusCode = response.code();
      if (statusCode >= 200 && statusCode < 300) {
        return MavenConfigProbeResult.ok(
            label + " 仓库连接成功（HTTP " + statusCode + "），仓库地址与凭据校验通过", statusCode);
      }
      if (statusCode == 401) {
        return MavenConfigProbeResult.fail(
            label + " 仓库认证失败（HTTP 401），请检查用户名和密码", statusCode);
      }
      if (statusCode == 403) {
        return MavenConfigProbeResult.fail(
            label + " 仓库无访问权限（HTTP 403），请检查该账号是否具备仓库读写权限", statusCode);
      }
      if (statusCode == 404) {
        return MavenConfigProbeResult.fail(
            label + " 仓库不存在（HTTP 404），请检查仓库名称与地址路径是否正确", statusCode);
      }
      return MavenConfigProbeResult.fail(
          label + " 仓库返回异常状态（HTTP " + statusCode + "），请检查仓库地址是否正确", statusCode);
    } catch (SocketTimeoutException e) {
      return MavenConfigProbeResult.fail(
          label + " 仓库连接超时，请检查仓库地址与网络是否可达", null);
    } catch (UnknownHostException e) {
      return MavenConfigProbeResult.fail(label + " 仓库无法解析主机名，请检查仓库地址", null);
    } catch (ConnectException e) {
      return MavenConfigProbeResult.fail(
          label + " 仓库无法连接，请检查服务是否启动及端口是否正确", null);
    } catch (SSLException e) {
      return MavenConfigProbeResult.fail(label + " 仓库 HTTPS 证书校验失败：" + e.getMessage(), null);
    } catch (IOException e) {
      return MavenConfigProbeResult.fail(label + " 仓库请求失败：" + e.getMessage(), null);
    }
  }

  private String normalizeProbeUrl(String mavenUrl) {
    String url = mavenUrl.trim();
    while (url.endsWith("/")) {
      url = url.substring(0, url.length() - 1);
    }
    return url + "/";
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
