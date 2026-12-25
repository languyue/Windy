package com.zj.client.handler.pipeline.executer.notify;

import com.zj.client.config.GlobalEnvConfig;
import com.zj.client.handler.feature.executor.compare.CompareOperator;
import com.zj.client.handler.feature.executor.compare.operator.CompareFactory;
import com.zj.client.handler.pipeline.executer.trigger.INodeTrigger;
import com.zj.client.handler.pipeline.executer.vo.PipelineStatusEvent;
import com.zj.client.handler.pipeline.executer.vo.QueryResponseModel;
import com.zj.client.service.BuildProcessRegistry;
import com.zj.common.concurrent.TimeWheel;
import com.zj.common.utils.TraceUtils;
import com.zj.contract.model.feature.CompareDefine;
import com.zj.contract.model.feature.CompareResult;
import com.zj.contract.model.pipeline.CompareParameter;
import com.zj.contract.model.pipeline.node.RefreshContext;
import com.zj.contract.model.pipeline.node.TaskNode;
import com.zj.contract.support.ResponseValueExtractor;
import com.zj.contract.support.enums.ProcessStatus;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import javax.annotation.PreDestroy;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * @author guyuelan
 * @since 2023/3/30
 */
@Slf4j
@Component
public class NodeStatusQueryLooper {

  public static final String DESCRIPTION_FORMAT = "比较响应字段:【%s】- 描述信息:%s";
  public static final String EXPECT_VALUE_FORMAT = "期待值:【%s】";
  public static final String RESULT_VALUE_FORMAT = "返回值:【%s】";
  public static final String OPERATOR_FORMAT = "操作符:【%s】";
  public static final String QUERY_ERROR_TIPS = "loop query status error";
  public static final int QUERY_INTERVAL_SECONDS = 5;
  /**
   * 时间轮 tick 固定 1 秒：业务最小可配轮询间隔为 1 秒，tick 不得大于 1 秒
   */
  private static final long QUERY_WHEEL_TICK_MILLIS = 1000L;
  private static final int QUERY_WHEEL_SIZE = 512;
  /**
   * 停止标记的保留时长，只需覆盖停止瞬间在途查询的返回窗口
   * */
  private static final long STOP_MARK_RETAIN_MILLIS = TimeUnit.MINUTES.toMillis(10);
  private final Map<String, INodeTrigger<?>> remoteInvokerMap;
  private final Map<String, Long> stopPipelineHistoryMap = new ConcurrentHashMap<>();
  private final Map<String, Integer> queryAttempts = new ConcurrentHashMap<>();
  private final TimeWheel<TaskNode> timeWheel;
  private final Executor executorService;
  private final CompareFactory compareFactory;
  private final GlobalEnvConfig globalEnvConfig;
  private final BuildProcessRegistry buildProcessRegistry;


  public NodeStatusQueryLooper(List<INodeTrigger<?>> remoteInvokers,
      @Qualifier("loopQueryPool") Executor executorService, CompareFactory compareFactory,
      GlobalEnvConfig globalEnvConfig, BuildProcessRegistry buildProcessRegistry) {
    remoteInvokerMap = remoteInvokers.stream()
        .collect(Collectors.toMap(invoker -> invoker.type().name(), invoker -> invoker));
    this.executorService = executorService;
    this.compareFactory = compareFactory;
    this.globalEnvConfig = globalEnvConfig;
    this.buildProcessRegistry = buildProcessRegistry;
    this.timeWheel = new TimeWheel<>(QUERY_WHEEL_TICK_MILLIS, QUERY_WHEEL_SIZE, this::dispatchQuery);
    this.timeWheel.start();
  }

  public void addQueryTask(TaskNode node) {
    String taskId = taskIdOf(node);
    int attempts = queryAttempts.getOrDefault(taskId, 0);
    queryAttempts.put(taskId, attempts + 1);
    long delaySeconds = PollBackoffPolicy.nextDelaySeconds(node, attempts);
    log.debug("schedule query task recordId={} attempts={} delaySeconds={}", node.getRecordId(),
        attempts, delaySeconds);
    timeWheel.schedule(taskId, node.getHistoryId(), TimeUnit.SECONDS.toMillis(delaySeconds), node);
  }

  public Integer getWaitQuerySize() {
    return timeWheel.pendingSize();
  }

  /**
   * 时间轮到点回调：只做投递，查询本身在 loopQueryPool 执行；池满时节点不能被静默丢掉，
   * 重新排队等下一轮，超时判断照常生效
   */
  private void dispatchQuery(TimeWheel.ScheduledTask<TaskNode> scheduledTask) {
    TaskNode node = scheduledTask.getPayload();
    try {
      executorService.execute(() -> {
        //轮询线程没有请求上下文，从派发的 TaskNode 恢复 traceId，查询结束即清
        if (StringUtils.isNotBlank(node.getTraceId())) {
          TraceUtils.putTrace(node.getTraceId());
        }
        try {
          runQuery(node);
        } finally {
          TraceUtils.removeTrace();
        }
      });
    } catch (RejectedExecutionException e) {
      log.warn("query task rejected, requeue next cycle recordId={}", node.getRecordId());
      cycleRunTask(node);
    }
  }

  private void runQuery(TaskNode node) {
    try {
      INodeTrigger<?> remoteInvoker = remoteInvokerMap.get(node.getExecuteType());
      QueryResponseModel queryResponse = remoteInvoker.queryStatus(node.getRefreshContext(), node);
      if (Objects.isNull(queryResponse)) {
        handleDefaultError(node);
        return;
      }
      //每轮查询只打标识字段，序列化整个响应体是这一条链路上最贵的操作
      log.info("get query status recordId={} status={} messageSize={}", node.getRecordId(),
          queryResponse.getStatus(),
          Objects.isNull(queryResponse.getMessage()) ? 0 : queryResponse.getMessage().size());

      if (isPipelineStopped(node.getHistoryId())) {
        log.info("record result ignore , because pipeline is stop historyId={} recordId={}",
            node.getHistoryId(), node.getRecordId());
        finishQuery(node);
        return;
      }

      if (Objects.isNull(queryResponse.getStatus())) {
        log.info("get task record status is empty. recordId={}", node.getRecordId());
        cycleRunTask(node);
        return;
      }

      if (!Objects.equals(ProcessStatus.RUNNING.getType(), queryResponse.getStatus())) {
        handleRecordFinalStatus(node, queryResponse);
        return;
      }
      cycleRunTask(node);
    } catch (Exception e) {
      log.info(QUERY_ERROR_TIPS, e);
      handleDefaultError(node);
    }
  }

  private void handleDefaultError(TaskNode node) {
    QueryResponseModel queryResponse = new QueryResponseModel();
    queryResponse.setStatus(ProcessStatus.FAIL.getType());
    queryResponse.setData(Collections.emptyMap());
    // message 必须是可变列表：断言失败时还会追加比较明细，原来的 singletonList 会抛 UnsupportedOperationException
    queryResponse.addMessage(QUERY_ERROR_TIPS);
    try {
      handleRecordFinalStatus(node, queryResponse);
    } catch (Exception e) {
      log.error("handle default error failed recordId={}", node.getRecordId(), e);
    }
  }

  private void handleRecordFinalStatus(TaskNode node, QueryResponseModel response) {
    try {
      try {
        compareResultWithExpect(node, response);
      } catch (Exception e) {
        // 断言异常不能阻断终态上报，否则节点会永久停留在 RUNNING
        log.error("compare result with expect error recordId={}", node.getRecordId(), e);
        response.setStatus(ProcessStatus.FAIL.getType());
        response.addMessage(QUERY_ERROR_TIPS);
      }
      notifyStatus(node, response);
    } finally {
      finishQuery(node);
    }
  }

  /**
   * 节点结束轮询后清理触发器暂存状态与重试计数，避免节点停止/失败后残留
   */
  private void finishQuery(TaskNode node) {
    if (Objects.isNull(node)) {
      return;
    }
    String recordId = node.getRecordId();
    queryAttempts.remove(taskIdOf(node));
    INodeTrigger<?> remoteInvoker = remoteInvokerMap.get(node.getExecuteType());
    if (Objects.isNull(remoteInvoker)) {
      return;
    }
    try {
      remoteInvoker.onQueryFinished(node);
    } catch (Exception e) {
      log.warn("clean node query context error recordId={}", recordId, e);
    }
  }

  /**
   * 调度唯一键：优先运行记录Id，缺失时退化为历史与节点组合键，保证同一节点重复调度可以覆盖
   */
  private String taskIdOf(TaskNode node) {
    if (StringUtils.isNotBlank(node.getRecordId())) {
      return node.getRecordId();
    }
    return StringUtils.defaultString(node.getHistoryId()) + "#"
        + StringUtils.defaultString(node.getNodeId());
  }

  /**
   * 将查询的成功的结果与配置的期望值比较
   */
  private void compareResultWithExpect(TaskNode node, QueryResponseModel responseModel) {
    //如果没有断言比较直接退出
    RefreshContext refreshContext = node.getRefreshContext();
    List<CompareParameter> compareConfigs =
        Objects.isNull(refreshContext) ? null : refreshContext.getCompareConfig();
    if (CollectionUtils.isEmpty(compareConfigs) || MapUtils.isEmpty(responseModel.getData())) {
      log.info("compare info is empty or response data is empty");
      return;
    }

    Map<String, Object> map = responseModel.getData();
    boolean anyMatch = compareConfigs.stream().anyMatch(compareInfo -> {
      CompareResult compareResult = handleCompare(map, compareInfo);
      if (!compareResult.isCompareSuccess()) {
        responseModel.setStatus(ProcessStatus.FAIL.getType());
        if (StringUtils.isNotBlank(compareResult.getErrorMessage())) {
          responseModel.addMessage(compareResult.getErrorMessage());
        }
        List<String> tips = exchangeTips(map, compareInfo);
        responseModel.getMessage().addAll(tips);
      }
      return !compareResult.isCompareSuccess();
    });

    //如果比较值都成功，那么就可以判断当前任务状态为成功
    if (!anyMatch) {
      responseModel.setStatus(ProcessStatus.SUCCESS.getType());
    }
    log.info("feature result compare with expect = {}", !anyMatch);
  }

  private CompareResult handleCompare(Map<String, Object> response, CompareParameter compareInfo) {
    CompareOperator compareOperator =
        compareFactory.getOperator(compareInfo.getOperator(), compareInfo.getValueType());
    if (Objects.isNull(compareOperator)) {
      // 未知操作符返回失败结果而不是抛异常，避免轮询线程崩溃、终态无法上报
      CompareResult compareResult = new CompareResult();
      compareResult.setCompareSuccess(false);
      compareResult.setErrorMessage("not support operator [" + compareInfo.getOperator() + "]");
      log.info("not support compare operator compareKey={} operator={}",
          compareInfo.getCompareKey(), compareInfo.getOperator());
      return compareResult;
    }
    CompareDefine compareDefine = new CompareDefine();
    compareDefine.setResponseValue(extractCompareValue(response, compareInfo.getCompareKey()));
    compareDefine.setExpectValue(compareInfo.getValue());
    try {
      return compareOperator.compare(compareDefine);
    } catch (Exception e) {
      //单个断言比较异常不能打断整条终态上报，转为可读的断言失败明细
      log.warn("compare error compareKey={} operator={}", compareInfo.getCompareKey(),
          compareInfo.getOperator(), e);
      CompareResult compareResult = new CompareResult();
      compareResult.setCompareSuccess(false);
      compareResult.setErrorMessage("compare error: " + e.getMessage());
      return compareResult;
    }
  }

  private List<String> exchangeTips(Map<String, Object> response, CompareParameter compareInfo) {
    if (MapUtils.isEmpty(response)) {
      return Collections.emptyList();
    }
    String desc = String.format(DESCRIPTION_FORMAT, compareInfo.getCompareKey(),
        compareInfo.getDescription());
    String expectDesc = String.format(EXPECT_VALUE_FORMAT, compareInfo.getValue());
    String operatorDesc = String.format(OPERATOR_FORMAT, compareInfo.getOperator());
    String resultDesc = String.format(RESULT_VALUE_FORMAT,
        extractCompareValue(response, compareInfo.getCompareKey()));
    return Arrays.asList(desc, resultDesc, operatorDesc, expectDesc);
  }

  /**
   * 断言字段支持嵌套路径（如 data.status），未命中时回退为顶层 key 查找
   */
  private Object extractCompareValue(Map<String, Object> response, String compareKey) {
    Object value = ResponseValueExtractor.extract(response, compareKey);
    if (Objects.isNull(value) && Objects.nonNull(response) && response.containsKey(compareKey)) {
      value = response.get(compareKey);
    }
    return value;
  }

  private static void notifyStatus(TaskNode node, QueryResponseModel responseModel) {
    PipelineStatusEvent statusEvent = PipelineStatusEvent.builder()
        .taskNode(node)
        .processStatus(ProcessStatus.exchange(responseModel.getStatus()))
        .errorMsg(responseModel.getMessage())
        .context(responseModel.getContext())
        .build();
    PipelineEventFactory.sendNotifyEvent(statusEvent);
  }

  private void cycleRunTask(TaskNode node) {
    if (checkRunTimeout(node)) {
      log.info("node record run timeout recordId={}", node.getRecordId());
      //先终止仍在运行的构建进程，避免超时后子进程继续空转占用构建槽位
      buildProcessRegistry.cancelRecord(node.getRecordId());
      QueryResponseModel queryResponseModel = new QueryResponseModel();
      queryResponseModel.setStatus(ProcessStatus.TIMEOUT.getType());
      queryResponseModel.addMessage(ProcessStatus.TIMEOUT.getDesc());
      handleRecordFinalStatus(node, queryResponseModel);
      return;
    }
    addQueryTask(node);
  }

  /**
   * 任务执行超过最大超时时间退出循环查询
   */
  private boolean checkRunTimeout(TaskNode taskNode) {
    long dateNow = System.currentTimeMillis();
    long mills = dateNow - taskNode.getExecuteTime();
    Long timeout = resolveTimeout(taskNode);
    return mills >= timeout;
  }

  /**
   * 轮询超时：优先取 v2 定义的 pollTimeoutMs，其次节点过期时间，最后全局配置
   */
  private Long resolveTimeout(TaskNode taskNode) {
    RefreshContext refreshContext = taskNode.getRefreshContext();
    if (Objects.nonNull(refreshContext) && Objects.nonNull(refreshContext.getPollTimeoutMs())
        && refreshContext.getPollTimeoutMs() > 0) {
      return refreshContext.getPollTimeoutMs();
    }
    return Optional.ofNullable(taskNode.getExpireTime()).filter(expire -> expire > 0)
        .orElseGet(globalEnvConfig::getLoopQueryTimeout);
  }

  public void stopPipeline(String historyId) {
    long dateNow = System.currentTimeMillis();
    stopPipelineHistoryMap.put(historyId, dateNow);
    evictExpiredStopMark(dateNow);
    List<TimeWheel.ScheduledTask<TaskNode>> removed = timeWheel.cancelGroup(historyId);
    removed.forEach(task -> finishQuery(task.getPayload()));
    log.info("add stop query historyId={} removed={}", historyId, removed.size());
  }

  /**
   * 停止标记只用于拦截停止瞬间还在途的查询结果，超过保留期自动失效，
   * 不能做成读取时 remove：同一流水线可能同时有多个节点在途，只有第一个会被拦住
   * */
  private boolean isPipelineStopped(String historyId) {
    Long stopTime = stopPipelineHistoryMap.get(historyId);
    if (Objects.isNull(stopTime)) {
      return false;
    }
    if (System.currentTimeMillis() - stopTime > STOP_MARK_RETAIN_MILLIS) {
      stopPipelineHistoryMap.remove(historyId);
      return false;
    }
    return true;
  }

  /**
   * 停止流水线是低频操作，顺带清理已失效的标记，不另起线程
   * */
  private void evictExpiredStopMark(long dateNow) {
    stopPipelineHistoryMap.entrySet()
        .removeIf(entry -> dateNow - entry.getValue() > STOP_MARK_RETAIN_MILLIS);
  }

  @PreDestroy
  public void destroy() {
    timeWheel.close();
  }
}
