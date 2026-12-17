package com.zj.client.handler.notify;

import com.zj.contract.support.enums.NotifyType;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.event.TaskExecutionNotifyEvent;
import com.zj.contract.support.json.ContractJson;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.env.StandardEnvironment;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 本地持久化的镜像口径回归：文件必须是内存队列的覆盖式快照，而不是追加日志。
 *
 * @author guyuelan
 */
public class OptimizePersistLocalTest {

  private final StandardEnvironment environment = new StandardEnvironment();

  @Test
  void sameRecordShouldKeepOnlyOneEvent(@TempDir Path tempDir) {
    OptimizePersistLocal persistLocal = newPersistLocal(tempDir);
    persistLocal.persistNotify(event("r1", ProcessStatus.RUNNING));
    persistLocal.persistNotify(event("r1", ProcessStatus.SUCCESS));

    List<TaskExecutionNotifyEvent> events = persistLocal.getCacheList();
    assertEquals(1, events.size(), "同一记录只应保留一条");
    assertEquals(ProcessStatus.SUCCESS, events.get(0).getStatus(), "应保留最新状态");
  }

  @Test
  void fileShouldBeOverwrittenInsteadOfAppended(@TempDir Path tempDir) throws IOException {
    File file = tempDir.resolve("persist.log").toFile();
    OptimizePersistLocal persistLocal = new OptimizePersistLocal(environment, file);
    //刷盘阈值默认是 10，这里写 20 条；追加语义会让文件膨胀到上百行
    for (int index = 0; index < 20; index++) {
      persistLocal.persistNotify(event("r" + index, ProcessStatus.RUNNING));
    }
    persistLocal.destroy();

    List<String> lines = readLines(file);
    assertEquals(20, lines.size(), "文件行数应等于队列长度，实际=" + lines.size());
  }

  @Test
  void shouldRestoreEventsFromFile(@TempDir Path tempDir) {
    File file = tempDir.resolve("persist.log").toFile();
    OptimizePersistLocal persistLocal = new OptimizePersistLocal(environment, file);
    for (int index = 0; index < 20; index++) {
      persistLocal.persistNotify(event("r" + index, ProcessStatus.RUNNING));
    }
    persistLocal.destroy();

    //模拟进程重启：新实例必须从镜像文件恢复出全部未送达事件
    OptimizePersistLocal restarted = new OptimizePersistLocal(environment, file);
    assertEquals(20, restarted.getCacheList().size(), "重启后应恢复全部未送达事件");
  }

  @Test
  void removeCacheShouldRewriteFile(@TempDir Path tempDir) throws IOException {
    File file = tempDir.resolve("persist.log").toFile();
    OptimizePersistLocal persistLocal = new OptimizePersistLocal(environment, file);
    persistLocal.persistNotify(event("r1", ProcessStatus.RUNNING));
    persistLocal.persistNotify(event("r2", ProcessStatus.RUNNING));
    persistLocal.persistNotify(event("r3", ProcessStatus.RUNNING));

    persistLocal.removeCache(Arrays.asList(event("r1", ProcessStatus.RUNNING),
        event("r2", ProcessStatus.RUNNING)));

    assertEquals(1, persistLocal.getCacheList().size(), "发送成功的事件应出队");
    assertEquals(1, readLines(file).size(), "出队后镜像文件必须同步");
  }

  @Test
  void overflowShouldDropOldestEvent(@TempDir Path tempDir) {
    OptimizePersistLocal persistLocal = newPersistLocal(tempDir);
    //硬上限 1000，构造超限事件触发驱逐
    for (int index = 0; index < 1005; index++) {
      persistLocal.persistNotify(event("r" + index, ProcessStatus.RUNNING));
    }

    List<TaskExecutionNotifyEvent> events = persistLocal.getCacheList();
    assertEquals(1000, events.size(), "队列应稳定在硬上限");
    assertTrue(events.stream().noneMatch(event -> "r0".equals(event.getExecuteId())),
        "最旧的事件应被丢弃");
    assertTrue(events.stream().anyMatch(event -> "r1004".equals(event.getExecuteId())),
        "最新的事件必须保留");
  }

  @Test
  void restoreShouldCutLegacyFileToHardLimit(@TempDir Path tempDir) throws IOException {
    File file = tempDir.resolve("persist.log").toFile();
    //模拟旧格式膨胀文件：追加写盘留下 1200 行
    StringBuilder content = new StringBuilder();
    for (int index = 0; index < 1200; index++) {
      content.append(ContractJson.write(event("r" + index, ProcessStatus.RUNNING))).append('\n');
    }
    Files.write(file.toPath(), content.toString().getBytes(StandardCharsets.UTF_8));

    OptimizePersistLocal persistLocal = new OptimizePersistLocal(environment, file);

    List<TaskExecutionNotifyEvent> events = persistLocal.getCacheList();
    assertEquals(1000, events.size(), "恢复阶段也必须受硬上限约束");
    assertTrue(events.stream().noneMatch(event -> "r0".equals(event.getExecuteId())),
        "最旧的 200 条应被裁掉");
    assertTrue(events.stream().anyMatch(event -> "r1199".equals(event.getExecuteId())),
        "最新的事件必须保留");
  }

  private OptimizePersistLocal newPersistLocal(Path tempDir) {
    return new OptimizePersistLocal(environment, tempDir.resolve("persist.log").toFile());
  }

  private static List<String> readLines(File file) throws IOException {
    return Files.readAllLines(file.toPath(), StandardCharsets.UTF_8).stream()
        .filter(line -> !line.isBlank()).collect(Collectors.toList());
  }

  private static TaskExecutionNotifyEvent event(String executeId, ProcessStatus status) {
    return new TaskExecutionNotifyEvent().executeId(executeId).logId("log-" + executeId)
        .notifyType(NotifyType.UPDATE_NODE_RECORD).status(status);
  }
}
