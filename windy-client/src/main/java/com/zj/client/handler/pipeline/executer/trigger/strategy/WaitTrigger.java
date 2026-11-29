package com.zj.client.handler.pipeline.executer.trigger.strategy;

import com.zj.client.handler.pipeline.executer.trigger.INodeTrigger;
import com.zj.client.handler.pipeline.executer.vo.QueryResponseModel;
import com.zj.contract.pipeline.node.RefreshContext;
import com.zj.contract.pipeline.node.TaskNode;
import com.zj.common.enums.ExecuteType;
import com.zj.contract.pipeline.node.WaitContext;
import com.zj.contract.enums.ProcessStatus;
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
    countDownMap.put(taskNode.getRecordId(), countDownLatch);
    try {
      //等待只是计时：交给调度线程在到点时唤醒，不占业务池线程，一个调度线程可以同时承载大量等待
      long waitSeconds = Optional.ofNullable(context.getWaitTime()).orElse(0);
      delayScheduler.schedule(countDownLatch::countDown, waitSeconds, TimeUnit.SECONDS);
    } catch (RejectedExecutionException e) {
      log.warn("wait task rejected, finish immediately recordId={}", taskNode.getRecordId());
      countDownLatch.countDown();
    }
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
