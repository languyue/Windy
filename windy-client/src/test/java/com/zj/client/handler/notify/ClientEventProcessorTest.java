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

  private static TaskExecutionNotifyEvent event(String executeId) {
    return new TaskExecutionNotifyEvent().executeId(executeId).logId("log-" + executeId)
        .notifyType(NotifyType.UPDATE_NODE_RECORD).status(ProcessStatus.SUCCESS);
  }

  private static class RecordingMasterCallback implements IMasterCallback {

    private final List<String> sentExecuteIds;

    private RecordingMasterCallback(List<String> sentExecuteIds) {
      this.sentExecuteIds = sentExecuteIds;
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
      return true;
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
