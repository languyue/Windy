package com.zj.client.handler.pipeline.executer.trigger.strategy;

import com.zj.client.handler.pipeline.executer.trigger.INodeTrigger;
import com.zj.client.handler.pipeline.executer.vo.QueryResponseModel;
import com.zj.common.concurrent.WrapperRunnable;
import com.zj.contract.model.pipeline.node.RefreshContext;
import com.zj.contract.model.pipeline.node.TaskNode;
import com.zj.common.enums.ExecuteType;
import com.zj.contract.model.pipeline.node.WaitContext;
import com.zj.contract.support.enums.ProcessStatus;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 等待执行处理
 *
 * @author guyuelan
 * @since 2023/5/8
 */
@Slf4j
@Component
public class WaitTrigger implements INodeTrigger<WaitContext> {

  public static final String MESSAGE_TIPS = "等待执行结果";
  private final ConcurrentHashMap<String, CountDownLatch> countDownMap = new ConcurrentHashMap<>();
  private final ScheduledExecutorService delayScheduler;

  public WaitTrigger(@Qualifier("delayTriggerScheduler") ScheduledExecutorService delayScheduler) {
    this.delayScheduler = delayScheduler;
  }

  @Override
  public ExecuteType type() {
    return ExecuteType.WAIT;
  }

  @Override
  public void triggerRun(WaitContext context, TaskNode taskNode) {
    log.info("start run wait recordId={} waitTime={}", taskNode.getRecordId(), context.getWaitTime());
    //latch 同步注册，避免状态轮询先于异步任务执行时读不到
    CountDownLatch countDownLatch = new CountDownLatch(1);
    String recordId = taskNode.getRecordId();
    countDownMap.put(recordId, countDownLatch);
    try {
      //等待只是计时：交给调度线程在到点时唤醒，不占业务池线程，一个调度线程可以同时承载大量等待
      long waitSeconds = Optional.ofNullable(context.getWaitTime()).orElse(0);
      // 延迟任务在裸调度线程上执行，包装后携带提交线程的 traceId
      delayScheduler.schedule(WrapperRunnable.wrapper(() -> completeWait(recordId, countDownLatch)),
          waitSeconds, TimeUnit.SECONDS);
    } catch (RejectedExecutionException e) {
      log.warn("wait task rejected, finish immediately recordId={}", taskNode.getRecordId());
      //没有计时器就不会再有人来移除，直接结束并从等待表摘掉
      countDownLatch.countDown();
      countDownMap.remove(recordId, countDownLatch);
    }
  }

  /**
   * 到点即结束：先放行 latch，再从等待表移除。
   *
   * <p>不能只等 queryStatus 来移除：流水线停止或节点超时后不会再查询，这些条目会永久
   * 留在表里，既泄漏内存，也让监控上的等待数只增不减。</p>
   */
  private void completeWait(String recordId, CountDownLatch countDownLatch) {
    countDownLatch.countDown();
    countDownMap.remove(recordId, countDownLatch);
  }

  /**
   * 正在等待计时的节点数。等待不占业务线程，只看线程池会把这批在途节点漏掉
   */
  public Integer getWaitSize() {
    return countDownMap.size();
  }

  @Override
  public QueryResponseModel queryStatus(RefreshContext refreshContext, TaskNode taskNode) {
    QueryResponseModel responseModel = new QueryResponseModel();
    responseModel.setMessage(Collections.singletonList(MESSAGE_TIPS));
    responseModel.setStatus(ProcessStatus.RUNNING.getType());
    CountDownLatch countDownLatch = countDownMap.get(taskNode.getRecordId());
    if (Objects.isNull(countDownLatch)) {
      //client 重启后内存里的等待记录会丢失，此时按等待结束处理，避免节点空耗到超时
      log.warn("wait record is missing, treat as complete recordId={}", taskNode.getRecordId());
      responseModel.setStatus(ProcessStatus.SUCCESS.getType());
      return responseModel;
    }

    if (countDownLatch.getCount() > 0) {
      return responseModel;
    }

    log.info("wait task complete recordId={}", taskNode.getRecordId());
    responseModel.setStatus(ProcessStatus.SUCCESS.getType());
    countDownMap.remove(taskNode.getRecordId());
    return responseModel;
  }
}
