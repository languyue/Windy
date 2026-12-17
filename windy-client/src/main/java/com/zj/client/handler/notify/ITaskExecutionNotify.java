package com.zj.client.handler.notify;


import com.zj.contract.event.TaskExecutionNotifyEvent;

public interface ITaskExecutionNotify {

  /**
   * 提交一条执行结果通知，入本地队列后立即返回。
   *
   * <p>实际发送由消费者线程完成，调用方不必再等 master 的往返。
   * 同一记录（executeId + logId + notifyType）在发送前多次提交只保留最新一条，
   * 因此进度类通知可以放心地按行、按阶段重复提交。</p>
   */
  void submit(TaskExecutionNotifyEvent resultEvent);

}
