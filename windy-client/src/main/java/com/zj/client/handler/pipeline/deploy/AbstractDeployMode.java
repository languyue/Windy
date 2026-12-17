package com.zj.client.handler.pipeline.deploy;

import com.zj.client.handler.pipeline.executer.vo.QueryResponseModel;
import com.zj.contract.support.enums.ProcessStatus;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

public abstract class AbstractDeployMode<T extends DeployModeContext> implements IDeployMode<T>{

    /**
     * 部署状态由 deploy 线程写、轮询线程读，必须是并发容器。
     * 条目只服务于当次部署的轮询，超过保留期后惰性清理，避免进程长期运行时无界堆积
     * */
    private static final long STATUS_RETAIN_MILLIS = TimeUnit.HOURS.toMillis(2);

    protected final Map<String, QueryResponseModel> statusMap = new ConcurrentHashMap<>();
    private final Map<String, Long> statusUpdateTimes = new ConcurrentHashMap<>();

    public void updateDeployStatus(String recordId, ProcessStatus processStatus) {
        statusMap.put(recordId, convertStatus(processStatus, recordId));
        statusUpdateTimes.put(recordId, System.currentTimeMillis());
        evictExpiredStatus(processStatus);
    }

    public void updateDeployStatus(String recordId, ProcessStatus processStatus, List<String> messages) {
        statusMap.put(recordId, convertStatus(processStatus,recordId, messages));
        statusUpdateTimes.put(recordId, System.currentTimeMillis());
        evictExpiredStatus(processStatus);
    }

    /**
     * 只在本条部署进入终态时擦除过期条目，轮询中不产生额外遍历
     * */
    private void evictExpiredStatus(ProcessStatus processStatus) {
        if (!ProcessStatus.isCompleteStatus(processStatus.getType())) {
            return;
        }
        long expireBefore = System.currentTimeMillis() - STATUS_RETAIN_MILLIS;
        statusUpdateTimes.entrySet().removeIf(entry -> {
            if (entry.getValue() > expireBefore) {
                return false;
            }
            statusMap.remove(entry.getKey());
            return true;
        });
    }

    private QueryResponseModel convertStatus(ProcessStatus processStatus, String recordId){
        QueryResponseModel queryResponseModel = new QueryResponseModel();
        if (statusMap.containsKey(recordId)) {
            queryResponseModel = statusMap.get(recordId);
        }
        queryResponseModel.setStatus(processStatus.getType());
        queryResponseModel.addMessage(processStatus.getDesc());
        queryResponseModel.setData(Collections.singletonMap("status", processStatus.getType()));
        return queryResponseModel;
    }

    private QueryResponseModel convertStatus(ProcessStatus processStatus, String recordId, List<String> messages){
        QueryResponseModel queryResponseModel = new QueryResponseModel();
        if (statusMap.containsKey(recordId)) {
            queryResponseModel = statusMap.get(recordId);
        }
        queryResponseModel.setStatus(processStatus.getType());
        queryResponseModel.addAllMessage(messages);
        queryResponseModel.setData(Collections.singletonMap("status", processStatus.getType()));
        return queryResponseModel;
    }
}
