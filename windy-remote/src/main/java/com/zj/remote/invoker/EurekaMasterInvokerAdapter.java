package com.zj.remote.invoker;

import com.zj.contract.rpc.IMasterApi;
import com.zj.contract.rpc.IMasterCallback;
import com.zj.contract.model.dispatch.DispatchResult;
import com.zj.contract.model.dispatch.DispatchTaskModel;
import com.zj.contract.model.dispatch.FeatureDispatchResult;
import com.zj.contract.model.dispatch.GenerateDispatchResult;
import com.zj.contract.model.dispatch.PipelineDispatchResult;
import com.zj.contract.model.dispatch.StopDispatch;
import com.zj.contract.model.dispatch.StopDispatchResult;
import com.zj.contract.model.rpc.LocalArtifactUploadResult;
import com.zj.contract.model.rpc.MasterCollectDto;
import com.zj.contract.model.rpc.NodeRecordStatus;
import com.zj.contract.model.rpc.PluginCatalog;
import com.zj.contract.model.rpc.PluginInfo;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.model.rpc.ResponseStatusModel;
import com.zj.contract.event.TaskExecutionNotifyEvent;
import com.zj.remote.discover.DiscoverService;
import com.zj.remote.trace.TidInterceptor;
import com.zj.contract.interaction.discover.ServiceInstance;
import lombok.extern.slf4j.Slf4j;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
public class EurekaMasterInvokerAdapter extends BaseEurekaAdapter implements IMasterApi,
        IMasterCallback {
    private static final String DISPATCH_FEATURE_TASK = "http://WindyMaster/v1/devops/dispatch/task/feature";
    private static final String DISPATCH_PIPELINE_TASK = "http://WindyMaster/v1/devops/dispatch/task/pipeline";
    private static final String DISPATCH_GENERATE_TASK = "http://WindyMaster/v1/devops/dispatch/task/generate";
    private static final String NOTIFY_TASK_RESULT = "http://WindyMaster/v1/devops/dispatch/notify";
    private static final String QUERY_NODE_RECORD = "http://WindyMaster/v1/devops/master/record/%s";
    private static final ParameterizedTypeReference<ResponseMeta<NodeRecordStatus>> META_NODE_RECORD_STATUS =
            new ParameterizedTypeReference<ResponseMeta<NodeRecordStatus>>() {};
    private static final ParameterizedTypeReference<ResponseMeta<FeatureDispatchResult>> META_FEATURE_RESULT =
            new ParameterizedTypeReference<ResponseMeta<FeatureDispatchResult>>() {};
    private static final ParameterizedTypeReference<ResponseMeta<PipelineDispatchResult>> META_PIPELINE_RESULT =
            new ParameterizedTypeReference<ResponseMeta<PipelineDispatchResult>>() {};
    private static final ParameterizedTypeReference<ResponseMeta<GenerateDispatchResult>> META_GENERATE_RESULT =
            new ParameterizedTypeReference<ResponseMeta<GenerateDispatchResult>>() {};
    private static final ParameterizedTypeReference<ResponseMeta<StopDispatchResult>> META_STOP_RESULT =
            new ParameterizedTypeReference<ResponseMeta<StopDispatchResult>>() {};
    private static final ParameterizedTypeReference<ResponseStatusModel> TASK_STATUS =
            new ParameterizedTypeReference<ResponseStatusModel>() {};
    private static final ParameterizedTypeReference<ResponseMeta<PluginCatalog>> META_PLUGIN_CATALOG =
            new ParameterizedTypeReference<ResponseMeta<PluginCatalog>>() {};
    private static final ParameterizedTypeReference<ResponseMeta<PluginInfo>> META_PLUGIN_CONTENT =
            new ParameterizedTypeReference<ResponseMeta<PluginInfo>>() {};
    private static final ParameterizedTypeReference<ResponseMeta<MasterCollectDto>> META_MASTER_COLLECT =
            new ParameterizedTypeReference<ResponseMeta<MasterCollectDto>>() {};
    private static final ParameterizedTypeReference<ResponseMeta<Boolean>> META_BOOLEAN =
            new ParameterizedTypeReference<ResponseMeta<Boolean>>() {};
    public static final String STOP_DISPATCH_TASK = "http://WindyMaster/v1/devops/dispatch/stop";
    public static final String MASTER_MONITOR_URL = "http://%s/v1/devops/master/instance";
    public static final String GET_PLUGIN_LIST = "http://WindyMaster/v1/devops/master/plugins";
    public static final String GET_PLUGIN_CONTENT = "http://WindyMaster/v1/devops/master/plugins/%s";
    public static final String GET_FEATURE_TASK_STATUS = "http://WindyMaster/v1/devops/master/task/%s/status";
    private static final String UPLOAD_LOCAL_ARTIFACT = "http://%s/v1/devops/artifact/local/upload";
    private static final ParameterizedTypeReference<ResponseMeta<LocalArtifactUploadResult>> META_LOCAL_ARTIFACT_UPLOAD =
            new ParameterizedTypeReference<ResponseMeta<LocalArtifactUploadResult>>() {};
    private final DiscoverService discoverService;
    private final OkHttpClient artifactUploadClient = new OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(300, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .build();

    public EurekaMasterInvokerAdapter(RestTemplate restTemplate, DiscoverService discoverService) {
        super(restTemplate);
        this.discoverService = discoverService;
    }

    @Override
    public FeatureDispatchResult runFeatureTask(DispatchTaskModel dispatchTaskModel) {
        return postDispatchResult(DISPATCH_FEATURE_TASK, dispatchTaskModel, META_FEATURE_RESULT,
                FeatureDispatchResult::rejected);
    }

    @Override
    public GenerateDispatchResult runGenerateTask(DispatchTaskModel dispatchTaskModel) {
        return postDispatchResult(DISPATCH_GENERATE_TASK, dispatchTaskModel, META_GENERATE_RESULT,
                GenerateDispatchResult::rejected);
    }

    @Override
    public PipelineDispatchResult startPipelineTask(DispatchTaskModel dispatchTaskModel) {
        return postDispatchResult(DISPATCH_PIPELINE_TASK, dispatchTaskModel, META_PIPELINE_RESULT,
                PipelineDispatchResult::rejected);
    }

    @Override
    public ResponseStatusModel getFeatureTaskStatus(String taskRecordId) {
        String url = String.format(GET_FEATURE_TASK_STATUS, taskRecordId);
        return get(url, TASK_STATUS);
    }

    @Override
    public boolean notifyExecuteEvent(TaskExecutionNotifyEvent resultEvent) {
        List<ServiceInstance> serviceInstances = discoverService.getServiceInstances(DiscoverService.WINDY_MASTER);
        if (Objects.nonNull(serviceInstances)) {
            // 如果触发任务执行的master节点存在那么优先访问触发任务的master节点
            boolean notifySuccess = serviceInstances.stream()
                    .filter(serviceInstance -> Objects.equals(serviceInstance.getHost(), resultEvent.getMasterIP()))
                    .findFirst().map(serviceInstance -> notifyMasterDirectly(serviceInstance, resultEvent))
                    .orElse(false);
            if (notifySuccess) {
                return true;
            }
        }

        //master节点不可达或未处理成功时，尝试使用其他的master节点
        ResponseMeta<Boolean> fallbackMeta = post(NOTIFY_TASK_RESULT, resultEvent, META_BOOLEAN);
        boolean fallbackSuccess = Objects.nonNull(fallbackMeta) && Boolean.TRUE.equals(fallbackMeta.getData());
        log.info("notify event fallback result={}", fallbackSuccess);
        return fallbackSuccess;
    }

    /**
     * 直连触发任务的 master：HTTP 2xx 只代表请求送达，是否处理成功看响应体 data。
     * data=false 表示记录尚未创建等待重试，调用方必须保留事件而不是当作已送达
     */
    private boolean notifyMasterDirectly(ServiceInstance serviceInstance, TaskExecutionNotifyEvent resultEvent) {
        String url = NOTIFY_TASK_RESULT.replace(DiscoverService.WINDY_MASTER, serviceInstance.getHost());
        log.info("start notify master ip={} result", serviceInstance.getHost());
        Response response = postWithIp(url, resultEvent);
        if (Objects.isNull(response)) {
            return false;
        }
        try {
            if (!response.isSuccessful()) {
                return false;
            }
            ResponseMeta<Boolean> responseMeta = readEntity(response, META_BOOLEAN);
            return Objects.nonNull(responseMeta) && Boolean.TRUE.equals(responseMeta.getData());
        } catch (Exception e) {
            log.error("parse notify result error master={} message={}", serviceInstance.getHost(), e.toString());
            return false;
        } finally {
            response.close();
        }
    }

    @Override
    public NodeRecordStatus getNodeRecordStatus(String recordId) {
        String url = String.format(QUERY_NODE_RECORD, recordId);
        ResponseMeta<NodeRecordStatus> responseMeta = exchange(url, HttpMethod.GET, null, META_NODE_RECORD_STATUS);
        return Optional.ofNullable(responseMeta).map(ResponseMeta::getData).orElse(null);
    }

    @Override
    public PluginCatalog getPluginCatalog() {
        ResponseMeta<PluginCatalog> responseMeta = get(GET_PLUGIN_LIST, META_PLUGIN_CATALOG);
        if (Objects.isNull(responseMeta) || Objects.isNull(responseMeta.getData())) {
            //master 未给出有效响应时返回不可清理的空目录，client 本轮只跳过，不删除本地插件
            log.warn("get plugin catalog failed, mark it as not cleanable");
            return new PluginCatalog();
        }
        return responseMeta.getData();
    }

    @Override
    public PluginInfo getPluginContent(String pluginName) {
        String url = String.format(GET_PLUGIN_CONTENT, pluginName);
        ResponseMeta<PluginInfo> responseMeta = get(url, META_PLUGIN_CONTENT);
        return Optional.ofNullable(responseMeta).map(ResponseMeta::getData).orElse(null);
    }

    @Override
    public LocalArtifactUploadResult uploadLocalArtifact(String serviceName, String fileName,
            String digest, File artifactFile) {
        if (Objects.isNull(artifactFile) || !artifactFile.isFile()) {
            log.warn("upload local artifact failed, file not found path={}",
                    Objects.isNull(artifactFile) ? null : artifactFile.getAbsolutePath());
            return null;
        }
        List<ServiceInstance> serviceInstances = discoverService.getServiceInstances(DiscoverService.WINDY_MASTER);
        if (Objects.isNull(serviceInstances) || serviceInstances.isEmpty()) {
            log.warn("upload local artifact failed, no master instance available");
            return null;
        }
        for (ServiceInstance serviceInstance : serviceInstances) {
            LocalArtifactUploadResult result = uploadLocalArtifactToMaster(serviceInstance,
                    serviceName, fileName, digest, artifactFile);
            if (Objects.nonNull(result) && StringUtils.hasText(result.getRepoUrl())) {
                return result;
            }
        }
        return null;
    }

    private LocalArtifactUploadResult uploadLocalArtifactToMaster(ServiceInstance serviceInstance,
            String serviceName, String fileName, String digest, File artifactFile) {
        HttpUrl baseUrl = HttpUrl.parse(String.format(UPLOAD_LOCAL_ARTIFACT, serviceInstance.getHost()));
        if (Objects.isNull(baseUrl)) {
            return null;
        }
        HttpUrl uploadUrl = baseUrl.newBuilder()
                .addQueryParameter("serviceName", StringUtils.hasText(serviceName) ? serviceName : "")
                .addQueryParameter("fileName", fileName)
                .addQueryParameter("digest", StringUtils.hasText(digest) ? digest : "")
                .build();
        log.info("start upload local artifact master={} fileName={} size={}",
                serviceInstance.getHost(), fileName, artifactFile.length());
        Request request = new Request.Builder().url(uploadUrl)
                .header(TidInterceptor.HTTP_HEADER_TRACE_ID, currentTraceId())
                .post(RequestBody.create(MediaType.get("application/octet-stream"), artifactFile))
                .build();
        Response response = null;
        try {
            response = artifactUploadClient.newCall(request).execute();
            if (!response.isSuccessful()) {
                log.warn("upload local artifact failed master={} code={} fileName={}",
                        serviceInstance.getHost(), response.code(), fileName);
                return null;
            }
            ResponseMeta<LocalArtifactUploadResult> responseMeta =
                    readEntity(response, META_LOCAL_ARTIFACT_UPLOAD);
            return Optional.ofNullable(responseMeta).map(ResponseMeta::getData).orElse(null);
        } catch (Exception e) {
            log.error("upload local artifact error master={} fileName={}",
                    serviceInstance.getHost(), fileName, e);
            return null;
        } finally {
            if (Objects.nonNull(response)) {
                response.close();
            }
        }
    }

    @Override
    public StopDispatchResult stopDispatch(StopDispatch stopDispatch) {
        StopDispatchResult result = postDispatchResult(STOP_DISPATCH_TASK, stopDispatch, META_STOP_RESULT,
                StopDispatchResult::rejected);
        log.info("stop dispatch task status={} message={}", result.getStatus(), result.getMessage());
        return result;
    }

    /**
     * 调度结果统一解析：master不可达或报文异常时返回拒绝结果，调用方总能拿到状态与描述
     */
    private <T extends DispatchResult> T postDispatchResult(String url, Object body,
            ParameterizedTypeReference<ResponseMeta<T>> type, Function<String, T> rejectedFactory) {
        ResponseMeta<T> responseMeta = post(url, body, type);
        if (Objects.nonNull(responseMeta) && Objects.nonNull(responseMeta.getData())) {
            return responseMeta.getData();
        }

        String message = Objects.isNull(responseMeta) || !StringUtils.hasText(responseMeta.getMessage())
                ? "master节点不可达" : responseMeta.getMessage();
        log.info("dispatch task request failed url={} message={}", url, message);
        return rejectedFactory.apply(message);
    }

    /**
     * 并行拉取所有 master 实例的监控数据，单个实例不可达返回占位记录而不是被丢弃
     */
    @Override
    public List<MasterCollectDto> requestMasterMonitor() {
        List<ServiceInstance> serviceInstances = discoverService.getServiceInstances(DiscoverService.WINDY_MASTER);
        if (Objects.isNull(serviceInstances) || serviceInstances.isEmpty()) {
            return Collections.emptyList();
        }
        long methodStart = System.currentTimeMillis();
        List<CompletableFuture<MasterCollectDto>> futures = serviceInstances.stream()
                .map(service -> CompletableFuture.supplyAsync(() -> fetchMasterMonitor(service), monitorExecutor))
                .collect(Collectors.toList());
        List<MasterCollectDto> results = new ArrayList<>(futures.size());
        for (int i = 0; i < futures.size(); i++) {
            ServiceInstance service = serviceInstances.get(i);
            try {
                results.add(futures.get(i).get(MONITOR_TIMEOUT_SECONDS, TimeUnit.SECONDS));
            } catch (TimeoutException e) {
                results.add(unreachableMaster(service.getIp(), MONITOR_TIMEOUT_MESSAGE, methodStart));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                results.add(unreachableMaster(service.getIp(), MONITOR_TIMEOUT_MESSAGE, methodStart));
            } catch (ExecutionException e) {
                results.add(unreachableMaster(service.getIp(), monitorErrorMessage(e.getCause()), methodStart));
            } catch (Exception e) {
                results.add(unreachableMaster(service.getIp(), monitorErrorMessage(e), methodStart));
            }
        }
        return results;
    }

    private MasterCollectDto fetchMasterMonitor(ServiceInstance service) {
        long startMs = System.currentTimeMillis();
        String url = String.format(MASTER_MONITOR_URL, service.getHost());
        Response response = null;
        try {
            response = getMonitorWithIp(url);
            if (Objects.isNull(response)) {
                return unreachableMaster(service.getIp(), "实例无响应", startMs);
            }
            if (!response.isSuccessful()) {
                return unreachableMaster(service.getIp(), "HTTP " + response.code(), startMs);
            }
            ResponseMeta<MasterCollectDto> result = readEntity(response, META_MASTER_COLLECT);
            MasterCollectDto data = Optional.ofNullable(result).map(ResponseMeta::getData).orElse(null);
            if (Objects.isNull(data)) {
                String message = Optional.ofNullable(result).map(ResponseMeta::getMessage)
                        .filter(text -> !text.trim().isEmpty()).orElse("空响应");
                return unreachableMaster(service.getIp(), message, startMs);
            }
            fillMasterReachable(data, service.getIp());
            data.setElapsedMs(System.currentTimeMillis() - startMs);
            return data;
        } catch (Exception e) {
            log.debug("collect master monitor error ip={} message={}", service.getIp(), e.toString());
            return unreachableMaster(service.getIp(), monitorErrorMessage(e), startMs);
        } finally {
            if (Objects.nonNull(response)) {
                response.close();
            }
        }
    }

    private void fillMasterReachable(MasterCollectDto data, String ip) {
        data.setIp(ip);
        data.setReachable(true);
        data.setError(null);
        if (Objects.nonNull(data.getPhysics()) && Objects.isNull(data.getPhysics().getIp())) {
            data.getPhysics().setIp(ip);
        }
    }

    private MasterCollectDto unreachableMaster(String ip, String error, long startMs) {
        MasterCollectDto dto = new MasterCollectDto();
        dto.setIp(ip);
        dto.setReachable(false);
        dto.setError(error);
        dto.setElapsedMs(System.currentTimeMillis() - startMs);
        return dto;
    }
}
