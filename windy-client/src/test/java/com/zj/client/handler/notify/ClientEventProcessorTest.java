package com.zj.client.handler.notify;

import com.zj.remote.discover.InstanceMonitor;
import com.zj.contract.model.dispatch.DispatchTaskModel;
import com.zj.contract.model.dispatch.FeatureDispatchResult;
import com.zj.contract.support.enums.NotifyType;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.event.TaskExecutionNotifyEvent;
import com.zj.contract.rpc.IMasterCallback;
import com.zj.contract.model.rpc.LocalArtifactUploadResult;
import com.zj.contract.model.rpc.NodeRecordStatus;
import com.zj.contract.model.rpc.PluginCatalog;
import com.zj.contract.model.rpc.PluginInfo;
import com.zj.contract.model.rpc.ResponseStatusModel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.env.StandardEnvironment;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 启动恢复的事件必须立即发送，不能等 10 秒的定时重试。
 *
 * @author guyuelan
 */
public class ClientEventProcessorTest {

  @Test
  void restoredEventsShouldBeSentOnStartup(@TempDir Path tempDir) {
    File file = tempDir.resolve("persist.log").toFile();
    OptimizePersistLocal persistLocal = new OptimizePersistLocal(new StandardEnvironment(), file);
    persistLocal.persistNotify(event("r1"));
    persistLocal.persistNotify(event("r2"));
    persistLocal.destroy();

    //模拟进程重启：新实例从镜像文件恢复
    OptimizePersistLocal restored = new OptimizePersistLocal(new StandardEnvironment(), file);
    List<String> sentExecuteIds = new CopyOnWriteArrayList<>();
    ClientEventProcessor processor = new ClientEventProcessor(
        new InstanceMonitor(serviceId -> false), restored,
        new RecordingMasterCallback(sentExecuteIds), Runnable::run);

    //只触发启动回调，不触发定时任务
    processor.retryRestoredEvents();

    assertEquals(2, sentExecuteIds.size(), "恢复的事件应在启动后被立即发送一次");
  }

  @Test
  void failedNotifyShouldStayPersistedAndBeRetried(@TempDir Path tempDir) {
    File file = tempDir.resolve("persist.log").toFile();
    OptimizePersistLocal persistLocal = new OptimizePersistLocal(new StandardEnvironment(), file);
    List<String> sentExecuteIds = new CopyOnWriteArrayList<>();
    RecordingMasterCallback callback = new RecordingMasterCallback(sentExecuteIds);
    ClientEventProcessor processor = new ClientEventProcessor(
        new InstanceMonitor(serviceId -> false), persistLocal, callback, Runnable::run);

    // master 返回 false（记录尚未创建）时事件必须留在本地缓存等待重试
    callback.setResult(false);
    persistLocal.persistNotify(event("r1"));
    processor.retryRestoredEvents();
    assertEquals(1, persistLocal.getCacheList().size(), "master 返回 false 的事件不能从缓存移除");

    // master 恢复处理后重试应发送成功并清空缓存
    callback.setResult(true);
    processor.retryRestoredEvents();
    assertTrue(persistLocal.getCacheList().isEmpty(), "重试成功后事件应从缓存移除");
    assertEquals(2, sentExecuteIds.size(), "失败与成功各发送一次");
  }

  private static TaskExecutionNotifyEvent event(String executeId) {
    return new TaskExecutionNotifyEvent().executeId(executeId).logId("log-" + executeId)
        .notifyType(NotifyType.UPDATE_NODE_RECORD).status(ProcessStatus.SUCCESS);
  }

  private static class RecordingMasterCallback implements IMasterCallback {

    private final List<String> sentExecuteIds;
    private volatile boolean result = true;

    private RecordingMasterCallback(List<String> sentExecuteIds) {
      this.sentExecuteIds = sentExecuteIds;
    }

    private void setResult(boolean result) {
      this.result = result;
    }

    @Override
    public FeatureDispatchResult runFeatureTask(DispatchTaskModel dispatchTaskModel) {
      return null;
    }

    @Override
    public ResponseStatusModel getFeatureTaskStatus(String taskRecordId) {
      return null;
    }

    @Override
    public NodeRecordStatus getNodeRecordStatus(String recordId) {
      return null;
    }

    @Override
    public boolean notifyExecuteEvent(TaskExecutionNotifyEvent resultEvent) {
      sentExecuteIds.add(resultEvent.getExecuteId());
      return result;
    }

    @Override
    public PluginCatalog getPluginCatalog() {
      return null;
    }

    @Override
    public PluginInfo getPluginContent(String pluginName) {
      return null;
    }

    @Override
    public LocalArtifactUploadResult uploadLocalArtifact(String serviceName, String fileName,
        String digest, File artifactFile) {
      return null;
    }
  }
}
