package com.zj.master.dispatch.generate;

import com.zj.contract.model.feature.exec.GenerateParam;
import com.zj.contract.model.service.ApiModel;
import com.zj.contract.rpc.IClientInvoker;
import com.zj.contract.model.dispatch.DispatchTaskModel;
import com.zj.contract.model.dispatch.GenerateDispatchResult;
import com.zj.contract.model.pipeline.ServiceConfig;
import com.zj.contract.model.service.ApiParamModel;
import com.zj.common.enums.DispatchType;
import com.zj.contract.support.enums.LogType;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.log.DispatchLogBO;
import com.zj.domain.entity.bo.service.MicroserviceBO;
import com.zj.domain.entity.bo.service.ServiceApiBO;
import com.zj.domain.entity.bo.service.ServiceGenerateBO;
import com.zj.domain.entity.vo.GenerateMavenConfigDto;
import com.zj.domain.repository.pipeline.ISystemConfigQueryRepository;
import com.zj.domain.repository.service.IGenerateQueryRepository;
import com.zj.domain.repository.service.IMicroServiceQueryRepository;
import com.zj.domain.repository.service.IServiceApiQueryRepository;
import com.zj.master.dispatch.DispatchMetrics;
import com.zj.master.dispatch.IDispatchExecutor;
import com.zj.master.dispatch.MasterAddressResolver;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

@Component
public class GenerateDispatcher implements IDispatchExecutor {

  private final IGenerateQueryRepository generateRepository;
  private final IServiceApiQueryRepository serviceApiRepository;
  private final ISystemConfigQueryRepository systemConfigRepository;
  private final IMicroServiceQueryRepository serviceRepository;
  private final IClientInvoker clientInvoker;
  private final DispatchMetrics dispatchMetrics;
  private final MasterAddressResolver masterAddressResolver;

  /**
   * 正在同步下发中的生成任务数：生成是同步调用 client，调用在途时才计入
   */
  private final AtomicInteger inFlight = new AtomicInteger();

  public GenerateDispatcher(IGenerateQueryRepository generateRepository,
                            IServiceApiQueryRepository serviceApiRepository, ISystemConfigQueryRepository systemConfigRepository,
                            IMicroServiceQueryRepository serviceRepository, IClientInvoker clientInvoker,
                            DispatchMetrics dispatchMetrics, MasterAddressResolver masterAddressResolver) {
    this.generateRepository = generateRepository;
    this.serviceApiRepository = serviceApiRepository;
    this.systemConfigRepository = systemConfigRepository;
    this.serviceRepository = serviceRepository;
    this.clientInvoker = clientInvoker;
    this.dispatchMetrics = dispatchMetrics;
    this.masterAddressResolver = masterAddressResolver;
  }

  @Override
  public LogType type() {
    return LogType.GENERATE;
  }

  @Override
  public boolean isExistInJvm(DispatchLogBO taskLog) {
    return false;
  }

  @Override
  public GenerateDispatchResult dispatch(DispatchTaskModel task, String logId) {
    String serviceId = task.firstSourceId();
    ServiceGenerateBO serviceGenerate = generateRepository.getByService(serviceId);
    if (Objects.isNull(serviceGenerate)) {
      return GenerateDispatchResult.rejected("找不到服务生成配置");
    }

    GenerateParam generateParam = OrikaUtil.convert(serviceGenerate, GenerateParam.class);
    generateParam.setDispatchType(DispatchType.GENERATE.name());
    // 回写通知需要按触发任务的 master 节点直连，未设置时 client 只能通过广播兜底
    generateParam.setMasterIp(masterAddressResolver.resolve());
    //带上调度日志Id，client 回写通知时 master 才能把调度日志更新到终态
    generateParam.setLogId(logId);
    GenerateMavenConfigDto mavenConfig = systemConfigRepository.getMavenConfig();
    generateParam.setMavenUser(mavenConfig.getUserName());
    generateParam.setMavenPwd(mavenConfig.getPassword());
    generateParam.setMavenRepository(mavenConfig.getMavenUrl());
    generateParam.setServiceId(serviceId);

    List<String> apiIdList = task.getTriggerIds();
    if (CollectionUtils.isEmpty(apiIdList)) {
      return GenerateDispatchResult.rejected("没有指定要生成的API");
    }
    List<ServiceApiBO> apiList = serviceApiRepository.getServiceApiList(apiIdList);
    if (CollectionUtils.isEmpty(apiList)) {
      return GenerateDispatchResult.rejected("找不到可生成的API");
    }
    List<ApiModel> models = apiList.stream().filter(ServiceApiBO::isApi).map(api -> {
      ApiModel apiModel = OrikaUtil.convert(api, ApiModel.class);
      apiModel.setRequestParamList(OrikaUtil.convertList(api.getRequestParams(), ApiParamModel.class));
      apiModel.setResponseParamList(OrikaUtil.convertList(api.getResponseParams(), ApiParamModel.class));
      return apiModel;
    }).collect(Collectors.toList());
    generateParam.setApiList(models);

    MicroserviceBO service = serviceRepository.queryServiceDetail(serviceId);
    if (Objects.isNull(service)) {
      return GenerateDispatchResult.rejected("找不到服务信息");
    }
    ServiceConfig serviceConfig = service.getServiceConfig();
    if (Objects.nonNull(serviceConfig) && Objects.nonNull(serviceConfig.getServiceContext())) {
      generateParam.setBuildPath(serviceConfig.getServiceContext().getBuildVersion());
    }
    generateParam.setService(service.getServiceName());

    dispatchMetrics.recordAttempt();
    long startMs = System.currentTimeMillis();
    inFlight.incrementAndGet();
    boolean dispatchResult;
    try {
      dispatchResult = clientInvoker.runGenerateTask(generateParam);
    } catch (RuntimeException e) {
      dispatchMetrics.recordFailure();
      throw e;
    } finally {
      inFlight.decrementAndGet();
    }
    if (dispatchResult) {
      dispatchMetrics.recordSuccess(System.currentTimeMillis() - startMs);
    } else {
      dispatchMetrics.recordFailure();
    }
    return dispatchResult ? GenerateDispatchResult.accepted("生成任务已下发")
            : GenerateDispatchResult.rejected("生成任务下发失败");
  }

  @Override
  public boolean resume(DispatchLogBO taskLog) {
    return false;
  }

  /**
   * 生成任务同步下发，完成后即结束，没有排队中的待执行项
   */
  @Override
  public Integer getExecuteCount() {
    return 0;
  }

  @Override
  public Integer getRunningCount() {
    return inFlight.get();
  }
}
