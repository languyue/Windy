package com.zj.client.handler.notify;

import com.zj.contract.event.TaskExecutionNotifyEvent;
import com.zj.contract.support.json.ContractJson;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 通知失败事件的本地缓存。
 *
 * <p>内存里的 Map 是唯一真相，文件只是它的镜像：每次变化后全量覆盖，
 * 进程启动时读回来恢复。原来的实现每次把整个 list 追加到文件且从不清空，
 * 队列超过阈值后文件按 O(n²) 膨胀，恢复时还要整份读进内存。</p>
 *
 * @author guyuelan
 * @since 2023/5/24
 */
@Slf4j
@Component
public class OptimizePersistLocal implements DisposableBean {

  public static final String PERSIST_LOG = "persist.log";
  public static final String LINUX_PATH = "/opt/windy/persist/" + PERSIST_LOG;
  public static final String WINDOWS_PATH = "C:\\\\windy\\\\persist\\\\" + PERSIST_LOG;

  /**
   * 内存队列达到该值就刷一次盘，避免每条失败事件都写文件
   * */
  public static final String NOTIFY_ERROR_MAX_SIZE = "notify.error.max.size";
  public static final String DEFAULT_SIZE = "10";

  /**
   * 本地镜像文件路径，默认沿用容器内的固定目录
   * */
  public static final String PERSIST_PATH = "notify.persist.path";

  /**
   * 积压硬上限：master 长时间不可达时防止队列无限增长吃满内存
   * */
  private static final int MAX_PENDING = 1000;

  private static final String TEMP_FILE_SUFFIX = ".tmp";

  /**
   * 入队刷盘的最小间隔。队列达到阈值后每来一条事件都写全量镜像，
   * 会让磁盘开销重新变成 O(n²)，这里按时间窗限频；
   * 出队和停机必须立即落盘，不走限频
   * */
  private static final long FLUSH_INTERVAL_MILLIS = 1000L;

  /**
   * 按唯一键去重，同 key 只保留最新一条；
   * LinkedHashMap 覆盖已有 key 时不会改变它的位置
   * */
  private final Map<String, TaskExecutionNotifyEvent> pendingEvents = new LinkedHashMap<>();

  private final Environment environment;
  private File file;
  private long lastFlushTime = 0L;

  @Autowired
  public OptimizePersistLocal(Environment environment) {
    this(environment, resolveFilePath(environment));
  }

  /**
   * 供测试指定临时文件，避免依赖 /opt 目录的写权限
   * */
  OptimizePersistLocal(Environment environment, File file) {
    this.environment = environment;
    this.file = file;
    prepareFile();
    restoreFromFile();
  }

  private static File resolveFilePath(Environment environment) {
    String configuredPath = environment.getProperty(PERSIST_PATH);
    if (StringUtils.isNotBlank(configuredPath)) {
      return new File(configuredPath);
    }
    String os = System.getProperty("os.name");
    boolean windows = Objects.nonNull(os) && os.toLowerCase().startsWith("windows");
    return new File(windows ? WINDOWS_PATH : LINUX_PATH);
  }

  private void prepareFile() {
    try {
      File parent = file.getParentFile();
      if (Objects.nonNull(parent) && !parent.exists() && !parent.mkdirs()) {
        throw new IOException("create parent dir error, path=" + parent.getPath());
      }
      if (!file.exists() && !file.createNewFile()) {
        throw new IOException("create persist file error, path=" + file.getPath());
      }
    } catch (IOException e) {
      log.error("create target file error", e);
      tryRuntimeDir();
    }
  }

  private void tryRuntimeDir() {
    try {
      String path = new File("").getCanonicalPath();
      file = new File(path + File.separator + PERSIST_LOG);
      if (!file.exists() && !file.createNewFile()) {
        log.error("create current file error, path={}", file.getPath());
      }
    } catch (IOException ex) {
      log.error("create current file error", ex);
    }
  }

  /**
   * 进程启动时把上一次没送出去的事件灌回内存队列。
   *
   * <p>逐行读取而不是整份加载：历史实现按追加语义写盘，文件可能有几十万行，
   * 一次读进 List 会在启动期把内存顶翻。旧格式文件有多行重复内容，
   * 按 key 去重后天然兼容。</p>
   *
   * <p>边读边按硬上限裁剪，恢复阶段的内存占用同样受 {@link #MAX_PENDING} 约束；
   * 裁剪不逐条打日志，否则几十万行会刷爆 error 日志。</p>
   * */
  private void restoreFromFile() {
    int dropped = 0;
    try (BufferedReader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
      String line = reader.readLine();
      while (Objects.nonNull(line)) {
        TaskExecutionNotifyEvent event = readEvent(line);
        if (Objects.nonNull(event)) {
          pendingEvents.put(NotifyEventHub.eventKey(event), event);
          if (pendingEvents.size() > MAX_PENDING && Objects.nonNull(removeOldest())) {
            dropped++;
          }
        }
        line = reader.readLine();
      }
    } catch (IOException e) {
      //已经读到的部分仍然有效，不整体回滚
      log.error("read persist log error, path={}", file.getPath(), e);
    }

    if (dropped > 0) {
      log.warn("restore events overflow, keep latest {} events, dropped {} older events",
          MAX_PENDING, dropped);
    }
    if (!pendingEvents.isEmpty()) {
      log.info("restore {} un-notified events from {}", pendingEvents.size(), file.getPath());
    }
  }

  private TaskExecutionNotifyEvent readEvent(String line) {
    if (StringUtils.isBlank(line)) {
      return null;
    }
    try {
      return ContractJson.read(line, TaskExecutionNotifyEvent.class);
    } catch (Exception e) {
      //单行损坏不能影响其它事件的恢复
      log.warn("read persist event error, this line is ignored", e);
      return null;
    }
  }

  /**
   * 记录一条发送失败的通知。同一记录只保留最新一条，达到阈值立即落盘
   * */
  public void persistNotify(TaskExecutionNotifyEvent resultEvent) {
    if (Objects.isNull(resultEvent) || Objects.isNull(resultEvent.getNotifyType())) {
      log.warn("receive a notify event without type, skip persist");
      return;
    }

    synchronized (pendingEvents) {
      pendingEvents.put(NotifyEventHub.eventKey(resultEvent), resultEvent);
      evictIfOverflow();
      if (pendingEvents.size() >= getMaxCacheSize()) {
        flushToFileIfNeeded();
      }
    }
  }

  private void flushToFileIfNeeded() {
    long now = System.currentTimeMillis();
    if (now - lastFlushTime < FLUSH_INTERVAL_MILLIS) {
      return;
    }
    lastFlushTime = now;
    flushToFile();
  }

  private void evictIfOverflow() {
    while (pendingEvents.size() > MAX_PENDING) {
      String oldestKey = removeOldest();
      if (Objects.isNull(oldestKey)) {
        return;
      }
      log.error("notify persist queue is full, drop the oldest event key={}", oldestKey);
    }
  }

  /**
   * 丢弃最旧的一条事件并返回它的唯一键，队列为空时返回 null。
   * LinkedHashMap 的迭代顺序就是插入顺序，第一个即最旧
   * */
  private String removeOldest() {
    Iterator<String> iterator = pendingEvents.keySet().iterator();
    if (!iterator.hasNext()) {
      return null;
    }
    String oldestKey = iterator.next();
    iterator.remove();
    return oldestKey;
  }

  private int getMaxCacheSize() {
    String maxSize = environment.getProperty(NOTIFY_ERROR_MAX_SIZE, DEFAULT_SIZE);
    try {
      int size = Integer.parseInt(maxSize);
      return size > 0 ? Math.min(size, MAX_PENDING) : Integer.parseInt(DEFAULT_SIZE);
    } catch (NumberFormatException e) {
      log.warn("invalid {} value={}, use default", NOTIFY_ERROR_MAX_SIZE, maxSize);
      return Integer.parseInt(DEFAULT_SIZE);
    }
  }

  @Override
  public void destroy() {
    synchronized (pendingEvents) {
      log.info("persist local is stopping, flush {} un-notified events", pendingEvents.size());
      flushToFile();
    }
  }

  /**
   * 待重试事件的快照。发送期间队列可能被其它线程修改，必须给副本
   * */
  public List<TaskExecutionNotifyEvent> getCacheList() {
    synchronized (pendingEvents) {
      return new ArrayList<>(pendingEvents.values());
    }
  }

  public void removeCache(List<TaskExecutionNotifyEvent> handledEvents) {
    if (Objects.isNull(handledEvents) || handledEvents.isEmpty()) {
      return;
    }

    synchronized (pendingEvents) {
      //按唯一标识移除，不能只按 executeId，否则发送成功的 CREATE 会连带删掉失败的 UPDATE
      handledEvents.forEach(event -> pendingEvents.remove(NotifyEventHub.eventKey(event)));
      //出队必须落盘，否则进程重启后会把已经送达的事件再发一遍
      flushToFile();
    }
  }

  /**
   * 把内存队列整体写成文件镜像。先写临时文件再原子替换，
   * 避免进程在写一半时退出留下残缺文件
   * */
  private void flushToFile() {
    StringBuilder content = new StringBuilder();
    pendingEvents.values().forEach(event -> appendEvent(content, event));

    File tempFile = new File(file.getPath() + TEMP_FILE_SUFFIX);
    try {
      Files.write(tempFile.toPath(), content.toString().getBytes(StandardCharsets.UTF_8));
      moveAtomically(tempFile, file);
    } catch (IOException e) {
      log.error("flush persist events error, path={}", file.getPath(), e);
      FileUtils.deleteQuietly(tempFile);
    }
  }

  private void appendEvent(StringBuilder content, TaskExecutionNotifyEvent event) {
    try {
      content.append(ContractJson.write(event)).append('\n');
    } catch (Exception e) {
      //单条序列化失败不能让整份镜像都写不出去
      log.error("write persist event error, type={} executeId={}", event.getNotifyType(),
          event.getExecuteId(), e);
    }
  }

  private void moveAtomically(File source, File target) throws IOException {
    try {
      Files.move(source.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE);
    } catch (AtomicMoveNotSupportedException e) {
      log.warn("atomic move not supported, fallback to replace, path={}", target.getPath());
      Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }
  }
}
