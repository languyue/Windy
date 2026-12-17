package com.zj.client.schedule;

import com.zj.client.handler.feature.executor.invoker.invoke.MethodInvoke;
import com.zj.client.handler.feature.executor.invoker.loader.PluginManager;
import com.zj.contract.rpc.IMasterCallback;
import com.zj.remote.discover.InstanceMonitor;
import com.zj.remote.discover.DiscoverService;
import com.zj.contract.model.rpc.PluginCatalog;
import com.zj.contract.model.rpc.PluginInfo;
import com.zj.contract.model.rpc.PluginSummary;
import com.zj.common.utils.TraceUtils;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * @author guyuelan
 * @since 2023/7/17
 */
@Slf4j
@Component
public class PluginLoadSchedule {

  private final IMasterCallback masterInvoker;
  private final PluginManager pluginManager;
  private final InstanceMonitor instanceMonitor;
  private final MethodInvoke methodInvoke;
  private final Executor pluginRefreshPool;

  /**
   * 合并并发的刷新请求：master 广播与定时轮询可能同时到达，
   * 同一时刻只允许一次拉取，避免两个线程同时向同一个 jar 文件写盘
   * */
  private final AtomicBoolean refreshing = new AtomicBoolean(false);

  public PluginLoadSchedule(IMasterCallback masterInvoker, PluginManager pluginManager,
      InstanceMonitor instanceMonitor, MethodInvoke methodInvoke,
      @Qualifier("pluginRefreshPool") Executor pluginRefreshPool) {
    this.masterInvoker = masterInvoker;
    this.pluginManager = pluginManager;
    this.instanceMonitor = instanceMonitor;
    this.methodInvoke = methodInvoke;
    this.pluginRefreshPool = pluginRefreshPool;
  }

  /**
   * 调度线程只负责按节奏投递：真正的拉取在 pluginRefreshPool 里执行，
   * 上一轮没结束时本次直接合并，避免 cron 重叠导致任务堆积在调度队列。
   * 与 master 广播触发的 {@link #refreshAsync()} 走同一条路径
   * */
  @Scheduled(cron = "0/5 * * * * ? ")
  public void loadSchedule() {
    refreshAsync();
  }

  /**
   * 触发一次插件拉取，master 广播与定时轮询共用。
   * 推送只是加速手段，定时轮询仍然是最终一致性的保障
   *
   * @return true 表示本次刷新已受理，false 表示已有刷新在进行中，本次请求被合并
   * */
  public boolean refreshAsync() {
    if (!refreshing.compareAndSet(false, true)) {
      log.info("plugin refresh already running, merge this request");
      return false;
    }
    try {
      pluginRefreshPool.execute(() -> {
        try {
          syncPlugins();
        } catch (Exception e) {
          log.error("refresh plugin error", e);
        } finally {
          refreshing.set(false);
        }
      });
      return true;
    } catch (Exception e) {
      //提交失败必须释放标志，否则后续刷新会被永久挡住
      refreshing.set(false);
      log.error("submit plugin refresh task error", e);
      return false;
    }
  }

  /**
   * 一次完整的插件对账：拉摘要、按需下载变更、清理多余插件。
   * 只允许在 pluginRefreshPool 的线程里执行
   * */
  private void syncPlugins() {
    if (instanceMonitor.isUnStable(DiscoverService.WINDY_MASTER)) {
      log.info("master instance is not ready, skip this round");
      return;
    }

    initTraceId();
    PluginCatalog catalog = masterInvoker.getPluginCatalog();
    if (Objects.isNull(catalog)) {
      log.warn("get plugin catalog is null, skip this round");
      return;
    }
    List<PluginSummary> plugins = Optional.ofNullable(catalog.getPlugins())
        .orElseGet(Collections::emptyList);

    //本地jar名直接列目录获取，避免文件名被转义后与主节点返回的名称比对不上
    Set<String> localNames = new HashSet<>(pluginManager.listLocalPluginNames());
    List<PluginSummary> needLoad = plugins.stream()
        .filter(plugin -> isPluginChanged(plugin, localNames))
        .collect(Collectors.toList());
    if (CollectionUtils.isNotEmpty(needLoad)) {
      log.info("find plugin to load={}", needLoad.stream().map(PluginSummary::getPluginName)
          .collect(Collectors.toList()));
      List<PluginInfo> savedList = downloadPluginContent(needLoad);
      if (savedList.size() < needLoad.size()) {
        log.error("part plugin save failed, saved={}, total={}", savedList.size(),
            needLoad.size());
      }
      //全部写盘失败就不必折腾类加载器，下一轮凭指纹自动重试
      if (CollectionUtils.isNotEmpty(savedList)) {
        methodInvoke.loadPluginFromDisk();
      }
    }

    //cleanAll 表示这份列表是 master 的完整快照：列表为空即一个可用插件都没有，本地需要全部清掉；
    //为 false 说明 master 没读到目录，此时不得删除任何本地插件
    if (catalog.isCleanAll()) {
      cleanDeletedPlugins(plugins, localNames);
    } else {
      log.warn("plugin catalog is not cleanable, keep local plugins");
    }
  }

  /**
   * 列表只给摘要，这里按需逐个下载内容。
   * 列表与内容是两次读取，若期间插件被替换则两次指纹对不上，
   * 放弃本次落盘，由下一轮重试，避免把旧内容写到新摘要名下
   * */
  private List<PluginInfo> downloadPluginContent(List<PluginSummary> needLoad) {
    List<PluginInfo> savedList = new ArrayList<>();
    needLoad.forEach(summary -> {
      String pluginName = summary.getPluginName();
      PluginInfo content = masterInvoker.getPluginContent(pluginName);
      if (Objects.isNull(content) || Objects.isNull(content.getFileData())) {
        log.error("plugin content is empty, name={}", pluginName);
        return;
      }
      String contentHash = StringUtils.trimToEmpty(content.getHashValue());
      if (StringUtils.isNotBlank(summary.getHashValue())
          && !summary.getHashValue().equalsIgnoreCase(contentHash)) {
        log.warn("plugin {} content changed during download, retry next round", pluginName);
        return;
      }
      if (pluginManager.saveJarPlugin(content)) {
        savedList.add(content);
      }
    });
    return savedList;
  }

  /**
   * 同名插件升级后jar名不变，只有内容指纹会变，所以必须比内容而不是比文件名
   * */
  private boolean isPluginChanged(PluginSummary plugin, Set<String> localNames) {
    String name = plugin.getPluginName();
    if (StringUtils.isBlank(name)) {
      log.warn("get a plugin without name, skip it");
      return false;
    }
    if (!localNames.contains(name)) {
      //本地没有这个jar，必须落地
      return true;
    }

    String remoteHash = StringUtils.trimToEmpty(plugin.getHashValue());
    if (StringUtils.isBlank(remoteHash)) {
      //主节点没给指纹时退化为按文件名判断，避免每轮重复下载
      log.warn("plugin {} has no hash value, only check the file name", name);
      return false;
    }

    String localHash = pluginManager.getLocalPluginMd5(name);
    //本地读不到或内容不同，都要重新落地
    return Objects.isNull(localHash) || !remoteHash.equalsIgnoreCase(localHash);
  }

  /**
   * 主节点已不再返回的插件，本地jar也要删除，否则重启后会被重新扫描加载
   * */
  private void cleanDeletedPlugins(List<PluginSummary> plugins, Set<String> localNames) {
    Set<String> remoteNames = plugins.stream().map(PluginSummary::getPluginName)
        .filter(StringUtils::isNotBlank).collect(Collectors.toSet());
    List<String> deleted = localNames.stream()
        .filter(name -> !remoteNames.contains(name)).collect(Collectors.toList());
    if (CollectionUtils.isEmpty(deleted)) {
      return;
    }

    deleted.forEach(name -> {
      log.warn("plugin {} is not in available plugins, remove it from this client", name);
      pluginManager.deleteLocalPlugin(name);
    });
    methodInvoke.loadPluginFromDisk();
  }

  private static void initTraceId() {
    TraceUtils.putTrace(UUID.randomUUID().toString().replace("-",""));
  }
}
