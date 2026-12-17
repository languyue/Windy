package com.zj.master.notify;

import com.zj.contract.support.enums.NotifyType;
import com.zj.contract.event.TaskExecutionNotifyEvent;

/**
 * @author guyuelan
 * @since 2023/5/17
 */
public interface INotifyEvent {

  NotifyType type();

  boolean handle(TaskExecutionNotifyEvent resultEvent);
}
