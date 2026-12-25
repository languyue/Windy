package com.zj.remote.invoker;

import com.zj.contract.rpc.IMasterCommand;
import com.zj.contract.model.rpc.command.ApproveCommand;
import com.zj.contract.model.rpc.command.PipelineHistoryCommand;
import com.zj.contract.model.rpc.command.PrNodeSyncCommand;
import com.zj.contract.model.rpc.command.TaskRecordCommand;
import com.zj.contract.model.rpc.ResponseMeta;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * master 运行态命令的远端实现。
 *
 * console 不写运行态表，需要改变 node_record、pipeline_history 等表时把命令下发给 master，
 * 由 master 的 MasterCommandRest 落地。
 *
 * @author guyuelan
 */
@Slf4j
public class EurekaMasterCommandAdapter extends BaseEurekaAdapter implements IMasterCommand {

    private static final String APPROVE_NODE = "http://WindyMaster/v1/devops/master/command/approve";
    private static final String CREATE_PIPELINE_HISTORY = "http://WindyMaster/v1/devops/master/command/history";
    private static final String CREATE_TASK_RECORD = "http://WindyMaster/v1/devops/master/command/task-record";
    private static final String DELETE_PIPELINE_HISTORY = "http://WindyMaster/v1/devops/master/command/history/%s";
    private static final String RETRY_PIPELINE_HISTORY = "http://WindyMaster/v1/devops/master/command/history/%s/retry";
    private static final String DELETE_NODE_RECORDS = "http://WindyMaster/v1/devops/master/command/node-record";
    private static final String DELETE_TASK_RECORD = "http://WindyMaster/v1/devops/master/command/task-record/%s";
    private static final String DELETE_TASK_RECORDS = "http://WindyMaster/v1/devops/master/command/task-records";
    private static final String DELETE_FEATURE_HISTORY = "http://WindyMaster/v1/devops/master/command/feature-history/%s";
    private static final String DELETE_FEATURE_HISTORIES = "http://WindyMaster/v1/devops/master/command/feature-histories";
    private static final String DELETE_FEATURE_HISTORIES_BY_FEATURES = "http://WindyMaster/v1/devops/master/command/feature-histories/features";
    private static final String REFRESH_PLUGINS = "http://WindyMaster/v1/devops/master/plugins/refresh";
    private static final String RELEASE_ENVIRONMENT_PORTS =
            "http://WindyMaster/v1/devops/master/command/environment/%s/ports/release";
    private static final String SYNC_PR_NODE =
            "http://WindyMaster/v1/devops/master/command/pr/node/sync";
    private static final String DELETE_DEPLOYMENT =
            "http://WindyMaster/v1/devops/master/command/deployment/%s";

    private static final ParameterizedTypeReference<ResponseMeta<Boolean>> META_BOOLEAN =
            new ParameterizedTypeReference<ResponseMeta<Boolean>>() {};
    private static final ParameterizedTypeReference<ResponseMeta<String>> META_STRING =
            new ParameterizedTypeReference<ResponseMeta<String>>() {};

    public EurekaMasterCommandAdapter(RestTemplate restTemplate) {
        super(restTemplate);
    }

    @Override
    public boolean approveNode(ApproveCommand command) {
        return postBoolean(APPROVE_NODE, command);
    }

    @Override
    public String createPipelineHistory(PipelineHistoryCommand command) {
        ResponseMeta<String> meta = exchange(CREATE_PIPELINE_HISTORY, HttpMethod.POST, command, META_STRING);
        return Optional.ofNullable(meta).map(ResponseMeta::getData).orElse(null);
    }

    @Override
    public String createTaskRecord(TaskRecordCommand command) {
        ResponseMeta<String> meta = exchange(CREATE_TASK_RECORD, HttpMethod.POST, command, META_STRING);
        return Optional.ofNullable(meta).map(ResponseMeta::getData).orElse(null);
    }

    @Override
    public boolean deletePipelineHistory(String pipelineId) {
        return deleteBoolean(String.format(DELETE_PIPELINE_HISTORY, pipelineId));
    }

    @Override
    public boolean retryPipelineHistory(String historyId) {
        return postBoolean(String.format(RETRY_PIPELINE_HISTORY, historyId), null);
    }

    @Override
    public boolean deleteNodeRecords(List<String> nodeIds) {
        return postBoolean(DELETE_NODE_RECORDS, nodeIds);
    }

    @Override
    public boolean deleteTaskRecord(String recordId) {
        return deleteBoolean(String.format(DELETE_TASK_RECORD, recordId));
    }

    @Override
    public boolean deleteTaskRecords(List<String> recordIds) {
        return postBoolean(DELETE_TASK_RECORDS, recordIds);
    }

    @Override
    public boolean deleteFeatureHistory(String historyId) {
        return deleteBoolean(String.format(DELETE_FEATURE_HISTORY, historyId));
    }

    @Override
    public boolean deleteFeatureHistories(List<String> historyIds) {
        return postBoolean(DELETE_FEATURE_HISTORIES, historyIds);
    }

    @Override
    public boolean deleteFeatureHistoriesByFeatureIds(List<String> featureIds) {
        return postBoolean(DELETE_FEATURE_HISTORIES_BY_FEATURES, featureIds);
    }

    @Override
    public boolean notifyPluginChanged() {
        return postBoolean(REFRESH_PLUGINS, null);
    }

    @Override
    public boolean releaseEnvironmentPorts(String envId) {
        return postBoolean(String.format(RELEASE_ENVIRONMENT_PORTS, envId), null);
    }

    @Override
    public boolean syncPrNode(PrNodeSyncCommand command) {
        return postBoolean(SYNC_PR_NODE, command);
    }

    @Override
    public boolean deleteDeployment(String deploymentId) {
        return deleteBoolean(String.format(DELETE_DEPLOYMENT, deploymentId));
    }

    private boolean postBoolean(String url, Object body) {
        ResponseMeta<Boolean> meta = exchange(url, HttpMethod.POST, body, META_BOOLEAN);
        return Objects.nonNull(meta) && Boolean.TRUE.equals(meta.getData());
    }

    private boolean deleteBoolean(String url) {
        ResponseMeta<Boolean> meta = exchange(url, HttpMethod.DELETE, null, META_BOOLEAN);
        return Objects.nonNull(meta) && Boolean.TRUE.equals(meta.getData());
    }
}
