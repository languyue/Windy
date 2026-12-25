package com.zj.remote.invoker;

import com.zj.common.concurrent.WrapperRunnable;
import com.zj.remote.discover.DiscoverService;
import com.zj.contract.interaction.discover.ServiceInstance;
import com.zj.contract.rpc.IClientInvoker;
import com.zj.contract.model.feature.exec.FeatureExecuteParam;
import com.zj.contract.model.feature.exec.GenerateParam;
import com.zj.contract.model.pipeline.node.TaskNode;
import com.zj.contract.model.rpc.ClientCollectDto;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.model.dispatch.StopDispatch;
import com.zj.contract.model.service.ToolLoadResult;
import com.zj.contract.model.service.ToolVersionDto;
import lombok.extern.slf4j.Slf4j;
import okhttp3.Response;
import org.apache.commons.lang.StringUtils;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;

@Slf4j
public class EurekaClientInvokerAdapter extends BaseEurekaAdapter implements IClientInvoker {

    private static final String DISPATCH_GENERATE_TASK = "http://WindyClient/v1/client/dispatch/generate";
    private static final String LOAD_LANGUAGE_VERSION = "http://%s/v1/devops/client/load/build/version";
    private static final String DISPATCH_PIPELINE_TASK = "http://WindyClient/v1/client/dispatch/pipeline";
    private static final String DISPATCH_PIPELINE_TASK_INSTANCE = "http://%s/v1/client/dispatch/pipeline";
    private static final String DISPATCH_FEATURE_TASK = "http://WindyClient/v1/client/dispatch/feature";
    private static final String MASTER_NOTIFY_CLIENT_STOP = "http://%s/v1/client/task/stop";
    private static final String CLIENT_REFRESH_PLUGINS = "http://%s/v1/client/plugins/refresh";
    public static final String CLIENT_MONITOR_URL = "http://%s/v1/devops/client/instance";
    private static final ParameterizedTypeReference<ResponseMeta<ToolLoadResult>> META_TOOL_LOAD_RESULT =
            new ParameterizedTypeReference<ResponseMeta<ToolLoadResult>>() {};
    private static final ParameterizedTypeReference<ResponseMeta<ClientCollectDto>> META_CLIENT_COLLECT =
            new ParameterizedTypeReference<ResponseMeta<ClientCollectDto>>() {};
    private static final ParameterizedTypeReference<ResponseMeta<Boolean>> META_BOOLEAN =
            new ParameterizedTypeReference<ResponseMeta<Boolean>>() {};

    private final DiscoverService discoverService;

    public EurekaClientInvokerAdapter(DiscoverService discoverService, RestTemplate restTemplate) {
        super(restTemplate);
        this.discoverService = discoverService;
    }

    @Override
    public boolean runGenerateTask(GenerateParam generateParam) {
        // client 异步提交，返回体 data=false 表示任务被拒绝（如生成线程池已满），不能只看 HTTP 2xx
        ResponseMeta<Boolean> responseMeta = post(DISPATCH_GENERATE_TASK, generateParam, META_BOOLEAN);
        boolean result = Objects.nonNull(responseMeta) && Boolean.TRUE.equals(responseMeta.getData());
        log.info("run generate response result ={}", result);
        return result;
    }

    @Override
    public boolean runPipelineTask(TaskNode pipelineTask, boolean isRequestSingle, String singleIp) {
        if (isRequestSingle) {
            Optional<ServiceInstance> optional =
                    discoverService.getServiceInstances(DiscoverService.WINDY_Client).stream()
                            .filter(service -> Objects.equals(service.getIp(), singleIp)).findAny();
            if (!optional.isPresent()) {
                log.info("send single request error, service not find ={}", singleIp);
                return false;
            }
            String url = DISPATCH_PIPELINE_TASK.replace(DiscoverService.WINDY_Client, optional.get().getHost());
            Response response = postWithIp(url, pipelineTask);
            if (Objects.nonNull(response)) {
                response.close();
            }
            return Optional.ofNullable(response).map(Response::isSuccessful).orElse(false);
        }
        boolean result = postForSuccess(DISPATCH_PIPELINE_TASK, pipelineTask);
        log.info("run pipeline response result ={}", result);
        return result;
    }

    @Override
    public boolean runPipelineTaskToInstance(TaskNode pipelineTask, String clientAddress) {
        if (StringUtils.isBlank(clientAddress)) {
            return false;
        }
        String url = String.format(DISPATCH_PIPELINE_TASK_INSTANCE, clientAddress);
        Response response = postWithIp(url, pipelineTask);
        boolean result = Objects.nonNull(response) && response.isSuccessful();
        if (Objects.nonNull(response)) {
            response.close();
        }
        log.info("dispatch pipeline task to instance={} result={}", clientAddress, result);
        return result;
    }

    @Override
    public boolean pingClient(String clientAddress) {
        if (StringUtils.isBlank(clientAddress)) {
            return false;
        }
        String url = String.format(CLIENT_MONITOR_URL, clientAddress);
        Response response = null;
        try {
            response = getMonitorWithIp(url);
            return Objects.nonNull(response) && response.isSuccessful();
        } catch (Exception e) {
            log.debug("ping client error address={} message={}", clientAddress, e.toString());
            return false;
        } finally {
            if (Objects.nonNull(response)) {
                response.close();
            }
        }
    }

    @Override
    public boolean runFeatureTask(FeatureExecuteParam featureTask) {
        boolean result = postForSuccess(DISPATCH_FEATURE_TASK, featureTask);
        log.info("run feature response status result ={}", result);
        return result;
    }

    @Override
    public void stopTaskLoopQuery(StopDispatch stopDispatch) {
        CompletableFuture.runAsync(WrapperRunnable.wrapper(() -> {
            List<ServiceInstance> windyClientInstances = discoverService.getWindyClientInstances();
            windyClientInstances.forEach(serviceInstance -> {
                String url = String.format(MASTER_NOTIFY_CLIENT_STOP, serviceInstance.getHost());
                log.info("start stop loop query task status targetId={} targetType={}", stopDispatch.getTargetId(),
                        stopDispatch.getLogType());
                Response response = postWithIp(url, stopDispatch);
                if (Objects.nonNull(response)) {
                    response.close();
                }
            });
        }));
    }

    @Override
    public List<ToolLoadResult> loadBuildTool(ToolVersionDto toolVersion) {
        List<ServiceInstance> serviceInstances = discoverService.getServiceInstances(DiscoverService.WINDY_Client);
        return serviceInstances.stream().map(service -> {
            ToolLoadResult toolLoadResult = new ToolLoadResult();
            toolLoadResult.setNodeIP(service.getIp());
            String url = String.format(LOAD_LANGUAGE_VERSION, service.getHost());
            Response response = postWithIp(url, toolVersion);
            if (Objects.isNull(response)) {
                toolLoadResult.setSuccess(false);
                return toolLoadResult;
            }
            try {
                ResponseMeta<ToolLoadResult> responseMeta = readEntity(response, META_TOOL_LOAD_RESULT);
                toolLoadResult.setSuccess(Optional.ofNullable(responseMeta).map(ResponseMeta::getData)
                        .map(ToolLoadResult::getSuccess).orElse(false));
            } catch (Exception e) {
                log.info("request client load tool error", e);
                toolLoadResult.setSuccess(false);
            } finally {
                response.close();
            }
            return toolLoadResult;
        }).collect(Collectors.toList());
    }

    @Override
    public void refreshPlugins() {
        // wrapper 恢复 MDC 后串行遍历：parallelStream 的 lambda 跑在 ForkJoinPool 上拿不到 MDC，
        // 且 client 节点数量很小，并行没有意义
        CompletableFuture.runAsync(WrapperRunnable.wrapper(
                () -> discoverService.getWindyClientInstances().forEach(serviceInstance -> {
                    String url = String.format(CLIENT_REFRESH_PLUGINS, serviceInstance.getHost());
                    log.info("notify client refresh plugin url={}", url);
                    Response response = postWithIp(url, Collections.emptyMap());
                    if (Objects.nonNull(response)) {
                        response.close();
                    }
                })));
    }

    /**
     * 并行拉取所有 client 实例的监控数据。
     *
     * <p>每个实例独立请求、独立超时：单个节点宕机只产生一条不可达占位记录（reachable=false，
     * error 说明原因），不再被 filter 静默丢弃；整批耗时不再随节点数线性叠加。</p>
     */
    @Override
    public List<ClientCollectDto> requestClientMonitor() {
        List<ServiceInstance> serviceInstances = discoverService.getServiceInstances(DiscoverService.WINDY_Client);
        if (Objects.isNull(serviceInstances) || serviceInstances.isEmpty()) {
            return Collections.emptyList();
        }
        long methodStart = System.currentTimeMillis();
        List<CompletableFuture<ClientCollectDto>> futures = serviceInstances.stream()
                .map(service -> CompletableFuture.supplyAsync(() -> fetchClientMonitor(service), monitorExecutor))
                .collect(Collectors.toList());
        List<ClientCollectDto> results = new ArrayList<>(futures.size());
        for (int i = 0; i < futures.size(); i++) {
            ServiceInstance service = serviceInstances.get(i);
            try {
                results.add(futures.get(i).get(MONITOR_TIMEOUT_SECONDS, TimeUnit.SECONDS));
            } catch (TimeoutException e) {
                results.add(unreachableClient(service.getIp(), MONITOR_TIMEOUT_MESSAGE, methodStart));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                results.add(unreachableClient(service.getIp(), MONITOR_TIMEOUT_MESSAGE, methodStart));
            } catch (ExecutionException e) {
                results.add(unreachableClient(service.getIp(), monitorErrorMessage(e.getCause()), methodStart));
            } catch (Exception e) {
                results.add(unreachableClient(service.getIp(), monitorErrorMessage(e), methodStart));
            }
        }
        return results;
    }

    private ClientCollectDto fetchClientMonitor(ServiceInstance service) {
        long startMs = System.currentTimeMillis();
        String url = String.format(CLIENT_MONITOR_URL, service.getHost());
        Response response = null;
        try {
            response = getMonitorWithIp(url);
            if (Objects.isNull(response)) {
                return unreachableClient(service.getIp(), "实例无响应", startMs);
            }
            if (!response.isSuccessful()) {
                return unreachableClient(service.getIp(), "HTTP " + response.code(), startMs);
            }
            ResponseMeta<ClientCollectDto> result = readEntity(response, META_CLIENT_COLLECT);
            ClientCollectDto data = Optional.ofNullable(result).map(ResponseMeta::getData).orElse(null);
            if (Objects.isNull(data)) {
                String message = Optional.ofNullable(result).map(ResponseMeta::getMessage)
                        .filter(text -> !text.trim().isEmpty()).orElse("空响应");
                return unreachableClient(service.getIp(), message, startMs);
            }
            fillClientReachable(data, service.getIp());
            data.setElapsedMs(System.currentTimeMillis() - startMs);
            return data;
        } catch (Exception e) {
            log.debug("collect client monitor error ip={} message={}", service.getIp(), e.toString());
            return unreachableClient(service.getIp(), monitorErrorMessage(e), startMs);
        } finally {
            if (Objects.nonNull(response)) {
                response.close();
            }
        }
    }

    private void fillClientReachable(ClientCollectDto data, String ip) {
        data.setIp(ip);
        data.setReachable(true);
        data.setError(null);
        if (Objects.nonNull(data.getPhysics()) && Objects.isNull(data.getPhysics().getIp())) {
            data.getPhysics().setIp(ip);
        }
    }

    private ClientCollectDto unreachableClient(String ip, String error, long startMs) {
        ClientCollectDto dto = new ClientCollectDto();
        dto.setIp(ip);
        dto.setReachable(false);
        dto.setError(error);
        dto.setElapsedMs(System.currentTimeMillis() - startMs);
        return dto;
    }
}
