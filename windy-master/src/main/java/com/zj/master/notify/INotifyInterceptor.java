package com.zj.master.notify;

import com.zj.contract.event.TaskExecutionNotifyEvent;

public interface INotifyInterceptor {

    /**
     * 事件通知之前处理
     * @param resultEvent 通知事件
     */
    default void before(TaskExecutionNotifyEvent resultEvent){}

    /**
     * 事件通知之后处理
     * @param handleResult 通知事件处理结果
     * @param resultEvent 通知事件
     */
    default void after(TaskExecutionNotifyEvent resultEvent, boolean handleResult){}
}
