package com.zj.client.handler.feature.executor.invoker;

/**
 * 异步执行点完成回调
 *
 * @author guyuelan
 */
public interface IAsyncExecuteListener {

  /**
   * 异步执行点执行完成，回调线程为异步执行线程
   *
   * @param status 异步执行点最终执行状态
   */
  void onAsyncExecuteComplete(int status);
}
