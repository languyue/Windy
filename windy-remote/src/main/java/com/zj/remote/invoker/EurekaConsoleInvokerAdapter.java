package com.zj.remote.invoker;

import com.zj.remote.discover.DiscoverService;
import com.zj.contract.interaction.discover.ServiceInstance;
import com.zj.contract.rpc.IConsoleInvoker;
import com.zj.contract.event.EnvironmentDeployEvent;
import com.zj.contract.event.PipelineFinishedEvent;
import com.zj.contract.model.pr.PrNodeRequest;
import com.zj.contract.model.pr.PrNodeSyncResult;
import com.zj.contract.model.rpc.ResponseMeta;
import org.springframework.core.ParameterizedTypeReference;

import java.io.IOException;
import lombok.extern.slf4j.Slf4j;
import okhttp3.Response;
import org.springframework.web.client.RestTemplate;

import java.util.Objects;

/**
 * console 事件通道的远端实现。
 *
 * console 注册名是 Windy，运行态进程用它来宣告执行结果，业务域自己决定后续变化。
 *
 * @author guyuelan
 */
@Slf4j
public class EurekaConsoleInvokerAdapter extends BaseEurekaAdapter implements IConsoleInvoker {

    private static final String PIPELINE_FINISHED = "http://%s/v1/devops/pipeline/finished";
    private static final String ENVIRONMENT_DEPLOY = "http://%s/v1/devops/environments/deploy-callback";
    private static final String PR_REVIEW_SYNC = "http://%s/v1/devops/pipeline/pr/internal/review/sync";
    private static final String PR_MERGE = "http://%s/v1/devops/pipeline/pr/internal/merge";
    private static final ParameterizedTypeReference<ResponseMeta<PrNodeSyncResult>> META_PR_NODE_RESULT =
            new ParameterizedTypeReference<ResponseMeta<PrNodeSyncResult>>() {};

    private final DiscoverService discoverService;

    public EurekaConsoleInvokerAdapter(RestTemplate restTemplate, DiscoverService discoverService) {
        super(restTemplate);
        this.discoverService = discoverService;
    }

    @Override
    public boolean notifyPipelineFinished(PipelineFinishedEvent event) {
        ServiceInstance console = discoverService.getWindyConsoleInstance();
        if (Objects.isNull(console)) {
            log.error("can not find console instance, drop pipeline finished event historyId={}",
                Objects.isNull(event) ? null : event.getHistoryId());
            return false;
        }

        String url = String.format(PIPELINE_FINISHED, console.getHost());
        log.info("notify console pipeline finished url={} historyId={}", url, event.getHistoryId());
        Response response = postWithIp(url, event);
        if (Objects.isNull(response)) {
            return false;
        }
        try {
            return response.isSuccessful();
        } finally {
            response.close();
        }
    }

    @Override
    public boolean notifyEnvironmentDeploy(EnvironmentDeployEvent event) {
        ServiceInstance console = discoverService.getWindyConsoleInstance();
        if (Objects.isNull(console)) {
            log.error("can not find console instance, drop environment deploy event envId={} serviceId={}",
                Objects.isNull(event) ? null : event.getEnvId(),
                Objects.isNull(event) ? null : event.getServiceId());
            return false;
        }

        String url = String.format(ENVIRONMENT_DEPLOY, console.getHost());
        log.info("notify console environment deploy url={} envId={} serviceId={}", url,
            event.getEnvId(), event.getServiceId());
        Response response = postWithIp(url, event);
        if (Objects.isNull(response)) {
            return false;
        }
        try {
            return response.isSuccessful();
        } finally {
            response.close();
        }
    }

    @Override
    public PrNodeSyncResult syncPrReview(PrNodeRequest request) {
        return invokePrNode(PR_REVIEW_SYNC, request, "review-sync");
    }

    @Override
    public PrNodeSyncResult mergePr(PrNodeRequest request) {
        return invokePrNode(PR_MERGE, request, "merge");
    }

    private PrNodeSyncResult invokePrNode(String path, PrNodeRequest request, String action) {
        ServiceInstance console = discoverService.getWindyConsoleInstance();
        if (Objects.isNull(console)) {
            log.error("can not find console instance, drop pr node request action={} prId={}", action,
                Objects.isNull(request) ? null : request.getPrId());
            return null;
        }
        String url = String.format(path, console.getHost());
        Response response = postWithIp(url, request);
        if (Objects.isNull(response)) {
            return null;
        }
        try {
            if (!response.isSuccessful()) {
                log.error("console pr node request failed action={} code={} prId={}", action,
                    response.code(), Objects.isNull(request) ? null : request.getPrId());
                return null;
            }
            ResponseMeta<PrNodeSyncResult> meta = readEntity(response, META_PR_NODE_RESULT);
            return Objects.isNull(meta) ? null : meta.getData();
        } catch (IOException e) {
            log.error("read console pr node response error action={} prId={}", action,
                Objects.isNull(request) ? null : request.getPrId(), e);
            return null;
        } finally {
            response.close();
        }
    }
}
