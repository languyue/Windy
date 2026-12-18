package com.zj.master.dispatch.feature;

import com.zj.contract.support.enums.LogType;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.model.dispatch.DispatchTaskModel;
import com.zj.contract.model.dispatch.FeatureDispatchResult;
import com.zj.common.id.UniqueIdService;
import com.zj.domain.entity.bo.feature.FeatureInfoBO;
import com.zj.domain.entity.bo.feature.TestCaseConfigBO;
import com.zj.domain.entity.bo.log.DispatchLogBO;
import com.zj.domain.repository.feature.ICaseGlobalContextQueryRepository;
import com.zj.domain.repository.feature.IFeatureQueryRepository;
import com.zj.domain.repository.feature.ITestCaseConfigQueryRepository;
import com.zj.domain.repository.log.IDispatchLogCommandRepository;
import com.zj.master.dispatch.IDispatchExecutor;
import com.zj.master.dispatch.task.FeatureExecuteProxy;
import com.zj.master.dispatch.task.FeatureTask;
import com.zj.contract.model.feature.exec.ExecuteContext;
import com.zj.contract.support.ParamValueCaster;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * @author guyuelan
 * @since 2023/5/18
 */
@Slf4j
@Component
public class FeatureDispatch implements IDispatchExecutor {

    public static final String TEMP_KEY = "temp_";
    private final IFeatureQueryRepository featureRepository;
    private final ITestCaseConfigQueryRepository testCaseConfigRepository;
    private final ICaseGlobalContextQueryRepository caseGlobalContextRepository;
    private final UniqueIdService uniqueIdService;
    private final FeatureExecuteProxy featureExecuteProxy;
    private final IDispatchLogCommandRepository dispatchLogRepository;

    public FeatureDispatch(IFeatureQueryRepository featureRepository,
                           ITestCaseConfigQueryRepository testCaseConfigRepository,
                           ICaseGlobalContextQueryRepository caseGlobalContextRepository,
                           UniqueIdService uniqueIdService, FeatureExecuteProxy featureExecuteProxy,
                           IDispatchLogCommandRepository dispatchLogRepository) {
        this.featureRepository = featureRepository;
        this.testCaseConfigRepository = testCaseConfigRepository;
        this.caseGlobalContextRepository = caseGlobalContextRepository;
        this.uniqueIdService = uniqueIdService;
        this.featureExecuteProxy = featureExecuteProxy;
        this.dispatchLogRepository = dispatchLogRepository;
    }

    @Override
    public LogType type() {
        return LogType.FEATURE;
    }

    @Override
    public boolean isExistInJvm(DispatchLogBO taskLog) {
        return featureExecuteProxy.isExitTask(taskLog.getSourceRecordId());
    }

    @Override
    public FeatureDispatchResult dispatch(DispatchTaskModel task, String logId) {
        List<String> featureIds = task.getSourceIds();
        if (CollectionUtils.isEmpty(featureIds)) {
            log.info("feature task has no source id, logId={}", logId);
            return FeatureDispatchResult.rejected("测试集任务没有可执行的用例");
        }
        FeatureInfoBO feature = featureRepository.getFeatureById(featureIds.get(0));
        if (Objects.isNull(feature)) {
            log.info("can not find feature id={} logId={}", featureIds.get(0), logId);
            return FeatureDispatchResult.rejected("找不到用例信息");
        }
        List<TestCaseConfigBO> caseConfigs = testCaseConfigRepository.getCaseConfigs(
                feature.getTestCaseId());
        ExecuteContext executeContext = buildTaskConfig(feature.getTestCaseId(), caseConfigs);
        FeatureTask featureTask = new FeatureTask();
        featureTask.setExecuteContext(executeContext);
        featureTask.addAll(featureIds);
        featureTask.setLogId(logId);

        //这个是临时的recordId，没有任何业务含义，只是为了支持多个用例的执行
        String tempRecordId =
                Optional.ofNullable(task.firstTriggerId()).filter(StringUtils::isNotBlank).orElseGet(() -> TEMP_KEY + uniqueIdService.getUniqueId());
        featureTask.setTaskRecordId(tempRecordId);

        featureExecuteProxy.execute(featureTask);
        return FeatureDispatchResult.accepted(tempRecordId);
    }

    @Override
    public boolean resume(DispatchLogBO taskLog) {
        log.info("not support resume temporary feature log={}", taskLog.getLogId());
        dispatchLogRepository.updateLogStatus(taskLog.getLogId(), ProcessStatus.FAIL.getType());
        return false;
    }

    /**
     * 全局参数以配置表的声明为基线，再叠加运行期回收回来的值。
     * 回收值存在 master 独占的 case_global_context，配置域本身不会被运行态改写。
     */
    private ExecuteContext buildTaskConfig(String caseId, List<TestCaseConfigBO> configs) {
        ExecuteContext executeContext = new ExecuteContext();
        if (CollectionUtils.isEmpty(configs)) {
            return executeContext;
        }

        for (TestCaseConfigBO config : configs) {
            //全局参数在配置表里存的是文本，先按声明类型还原；空值统一收敛成空串
            Object value = ParamValueCaster.cast(config.getValue(), config.getParamType());
            executeContext.set(config.getParamKey(), Optional.ofNullable(value).orElse(""));
        }

        Map<String, String> recoverValues = caseGlobalContextRepository.getContextValues(caseId);
        recoverValues.forEach((paramKey, paramValue) -> {
            if (executeContext.toMap().containsKey(paramKey)) {
                executeContext.set(paramKey, paramValue);
            }
        });
        return executeContext;
    }

    @Override
    public Integer getExecuteCount() {
        return featureExecuteProxy.getTaskSize();
    }

    @Override
    public Integer getRunningCount() {
        return featureExecuteProxy.getInFlightCount();
    }
}
