package com.zj.feature.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.zj.contract.event.PluginChangedEvent;
import com.zj.contract.rpc.IMasterCommand;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.task.TaskRejectedException;

/**
 * 插件变更通知测试：锁定通知通过指定线程池异步执行、通知异常仅记录不抛出、
 * 线程池拒绝时丢弃通知而非影响调用方。
 *
 * @author guyuelan
 */
@ExtendWith(MockitoExtension.class)
public class PluginChangeNotifierTest {

  @Mock
  private IMasterCommand masterCommand;

  @Test
  void onPluginChangedShouldIgnoreNullEvent() {
    PluginChangeNotifier notifier = new PluginChangeNotifier(masterCommand, Runnable::run);

    notifier.onPluginChanged(null);

    verifyNoInteractions(masterCommand);
  }

  @Test
  void onPluginChangedShouldNotifyMasterUsingGivenExecutor() {
    when(masterCommand.notifyPluginChanged()).thenReturn(true);
    PluginChangeNotifier notifier = new PluginChangeNotifier(masterCommand, Runnable::run);
    PluginChangedEvent event = new PluginChangedEvent();
    event.setReason("enable");

    notifier.onPluginChanged(event);

    verify(masterCommand).notifyPluginChanged();
  }

  @Test
  void onPluginChangedShouldSwallowNotifyException() {
    when(masterCommand.notifyPluginChanged()).thenThrow(new RuntimeException("master down"));
    PluginChangeNotifier notifier = new PluginChangeNotifier(masterCommand, Runnable::run);
    PluginChangedEvent event = new PluginChangedEvent();
    event.setReason("delete");

    assertDoesNotThrow(() -> notifier.onPluginChanged(event));

    verify(masterCommand).notifyPluginChanged();
  }

  @Test
  void onPluginChangedShouldSwallowRejectedExecution() {
    Executor rejectingExecutor = command -> {
      throw new TaskRejectedException("pool is full");
    };
    PluginChangeNotifier notifier = new PluginChangeNotifier(masterCommand, rejectingExecutor);
    PluginChangedEvent event = new PluginChangedEvent();
    event.setReason("enable");

    assertDoesNotThrow(() -> notifier.onPluginChanged(event));

    verifyNoInteractions(masterCommand);
  }
}
