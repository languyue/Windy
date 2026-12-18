package com.zj.remote.monitor.collector;

import com.sun.management.OperatingSystemMXBean;
import com.zj.common.utils.IpUtils;
import com.zj.contract.model.monitor.PhysicsCollect;
import com.zj.contract.model.monitor.PhysicsCollect.GarbageHistory;
import java.io.File;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryUsage;
import java.lang.management.ThreadMXBean;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;

/**
 * 实例信息收集。
 *
 * <p>所有 JVM 指标都做了取值防护：{@code getProcessCpuLoad()} 在预热阶段与部分容器环境下
 * 会返回 -1，直接乘 100 会得到 -100%；堆最大值为 -1 时做除法会得到负数或 Infinity。
 * 采集只读不写，任何非关键维度失败都降级为占位值，不能拖垮整份快照。</p>
 *
 * @author guyuelan
 * @since 2023/7/4
 */
@Slf4j
public class InstanceCollector {

  private static final String NOT_AVAILABLE = "—";

  /**
   * 每个 GC 收集器上次采集的累计值与时间戳，用于折算每分钟增量。
   * 采集频率与 console 轮询一致（约 10~30 秒一次），窗口内的增量比累计值更能反映当前 GC 压力
   */
  private static final ConcurrentHashMap<String, long[]> LAST_GC = new ConcurrentHashMap<>();

  public static PhysicsCollect collectPhysics() {
    long now = System.currentTimeMillis();
    PhysicsCollect physics = new PhysicsCollect();
    physics.setCollectEpochMs(now);
    physics.setIp(IpUtils.getLocalIP());
    physics.setCpuCores(Runtime.getRuntime().availableProcessors());

    OperatingSystemMXBean osBean = ManagementFactory.getPlatformMXBean(OperatingSystemMXBean.class);
    double processCpu = Objects.isNull(osBean) ? -1 : osBean.getProcessCpuLoad();
    physics.setCpu(formatPercent(processCpu));
    double systemCpu = Objects.isNull(osBean) ? -1 : osBean.getSystemCpuLoad();
    physics.setSystemCpu(formatPercent(systemCpu));
    physics.setLoadAverage(readLoadAverage(osBean));

    ThreadMXBean threadBean = ManagementFactory.getThreadMXBean();
    physics.setThreads(threadBean.getThreadCount());

    MemoryMXBean memoryBean = ManagementFactory.getMemoryMXBean();
    MemoryUsage heap = memoryBean.getHeapMemoryUsage();
    long heapUsed = Math.max(0L, heap.getUsed());
    long heapMax = heap.getMax();
    double heapPercent = heapMax > 0 ? heapUsed * 100.0 / heapMax : 0;
    physics.setHeap(formatPercentValue(heapPercent));
    physics.setHeapUsedBytes(heapUsed);
    physics.setHeapCommittedBytes(heap.getCommitted());
    physics.setHeapMaxBytes(heapMax > 0 ? heapMax : -1L);
    MemoryUsage nonHeap = memoryBean.getNonHeapMemoryUsage();
    physics.setNonHeapUsedBytes(Math.max(0L, nonHeap.getUsed()));
    physics.setMetaspaceUsedBytes(findMetaspaceUsed());

    physics.setHistories(collectGarbage(now));
    physics.setUptimeSeconds(ManagementFactory.getRuntimeMXBean().getUptime() / 1000L);
    physics.setDisk(readDiskUsage());
    return physics;
  }

  /**
   * 系统负载均值：Linux 读 /proc/loadavg 拿 1/5/15 分钟三个值，
   * 其他平台回退到 JVM 的单值接口，拿不到时给占位符
   */
  private static String readLoadAverage(OperatingSystemMXBean osBean) {
    try {
      File loadAvgFile = new File("/proc/loadavg");
      if (loadAvgFile.canRead()) {
        List<String> lines = Files.readAllLines(Paths.get("/proc/loadavg"), StandardCharsets.UTF_8);
        if (!lines.isEmpty()) {
          String[] parts = lines.get(0).trim().split("\\s+");
          if (parts.length >= 3) {
            return parts[0] + " / " + parts[1] + " / " + parts[2];
          }
        }
      }
    } catch (Exception e) {
      // 非 Linux 或读取受限时走 JVM 接口
    }
    double load = Objects.isNull(osBean) ? -1 : osBean.getSystemLoadAverage();
    if (load < 0) {
      return NOT_AVAILABLE;
    }
    return String.format(Locale.ROOT, "%.2f", load);
  }

  private static Long findMetaspaceUsed() {
    Long metaspaceUsed = null;
    for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
      if (Objects.isNull(pool.getName()) || !pool.getName().contains("Metaspace")) {
        continue;
      }
      MemoryUsage usage = pool.getUsage();
      if (Objects.isNull(usage)) {
        continue;
      }
      long used = Math.max(0L, usage.getUsed());
      metaspaceUsed = Objects.isNull(metaspaceUsed) ? used : Math.max(metaspaceUsed, used);
    }
    return metaspaceUsed;
  }

  /**
   * GC 收集器：保留累计次数/耗时，同时按两次采集之间的差值折算每分钟增量
   */
  private static List<GarbageHistory> collectGarbage(long now) {
    List<GarbageHistory> histories = new ArrayList<>();
    List<GarbageCollectorMXBean> gcBeans = ManagementFactory.getGarbageCollectorMXBeans();
    synchronized (LAST_GC) {
      for (GarbageCollectorMXBean gcBean : gcBeans) {
        GarbageHistory garbageHistory = new GarbageHistory();
        garbageHistory.setCollector(gcBean.getName());
        // 部分收集器不支持计数时返回 -1，统一收敛成 0
        long count = Math.max(0L, gcBean.getCollectionCount());
        long timeMs = Math.max(0L, gcBean.getCollectionTime());
        garbageHistory.setCollectCount(count);
        garbageHistory.setCollectTime(timeMs + " ms");

        long perMinCount = 0L;
        long perMinTime = 0L;
        long[] previous = LAST_GC.get(gcBean.getName());
        if (Objects.nonNull(previous)) {
          long elapsedMs = now - previous[2];
          long deltaCount = count - previous[0];
          long deltaTime = timeMs - previous[1];
          if (elapsedMs > 0 && deltaCount >= 0 && deltaTime >= 0) {
            perMinCount = Math.round(deltaCount * 60000.0 / elapsedMs);
            perMinTime = Math.round(deltaTime * 60000.0 / elapsedMs);
          }
        }
        LAST_GC.put(gcBean.getName(), new long[]{count, timeMs, now});
        garbageHistory.setRecentCountPerMin(perMinCount);
        garbageHistory.setRecentTimeMsPerMin(perMinTime);
        histories.add(garbageHistory);
      }
    }
    return histories;
  }

  /**
   * 工作目录所在磁盘的使用率，容器场景下比宿主机整体磁盘更贴近实际瓶颈
   */
  private static String readDiskUsage() {
    try {
      File workDir = new File(System.getProperty("user.dir", "."));
      long total = workDir.getTotalSpace();
      if (total <= 0) {
        return NOT_AVAILABLE;
      }
      long usable = workDir.getUsableSpace();
      double usedPercent = (total - usable) * 100.0 / total;
      return formatPercentValue(usedPercent);
    } catch (Exception e) {
      return NOT_AVAILABLE;
    }
  }

  /**
   * JVM 比例值（0~1）转百分比字符串，-1 表示暂不可用，按 0% 处理
   */
  private static String formatPercent(double load) {
    if (load < 0) {
      return formatPercentValue(0);
    }
    return formatPercentValue(load * 100.0);
  }

  private static String formatPercentValue(double percent) {
    double value = Math.min(100.0, Math.max(0.0, percent));
    return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toPlainString() + "%";
  }
}
