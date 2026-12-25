package com.zj.master.service;

import com.zj.contract.model.rpc.PluginCatalog;
import com.zj.contract.model.rpc.PluginInfo;
import com.zj.contract.model.rpc.PluginSummary;
import com.zj.domain.entity.bo.feature.PluginInfoBO;
import com.zj.domain.repository.feature.IPluginQueryRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * @author guyuelan
 * @since 2023/7/14
 */
@Slf4j
@Service
public class PluginsService {

  private final IPluginQueryRepository pluginRepository;

  public PluginsService(IPluginQueryRepository pluginRepository) {
    this.pluginRepository = pluginRepository;
  }

  /**
   * 插件列表经 client 轮询后直接落本地，出口只保留契约视图声明的字段，
   * 领域 BO 的 id/status/时间戳不外泄，避免 BO 字段变更变成隐式的线协议变更。
   *
   * 列表只返回摘要，插件文件内容走 {@link #getPluginContent(String)} 按需下载，
   * 避免 client 每轮轮询都拉取全部插件字节。
   *
   * 能读到仓储结果即说明本次是完整快照，即使为空也把 cleanAll 置 true，
   * 让 client 把本地残留的插件清掉。
   */
  public PluginCatalog getPluginCatalog() {
    List<PluginInfoBO> plugins = Optional.ofNullable(pluginRepository.getAllPlugins())
        .orElseGet(Collections::emptyList);
    PluginCatalog catalog = new PluginCatalog();
    catalog.setPlugins(plugins.stream().map(PluginsService::convertPluginSummary)
        .collect(Collectors.toList()));
    catalog.setCleanAll(true);
    return catalog;
  }

  /**
   * 按插件名返回插件内容，供 client 在本地指纹不匹配时下载
   */
  public PluginInfo getPluginContent(String pluginName) {
    PluginInfoBO plugin = pluginRepository.getPluginByName(pluginName);
    if (Objects.isNull(plugin)) {
      return null;
    }
    return convertPluginInfo(plugin);
  }

  private static PluginSummary convertPluginSummary(PluginInfoBO pluginInfoBO) {
    PluginSummary pluginSummary = new PluginSummary();
    pluginSummary.setPluginName(pluginInfoBO.getPluginName());
    pluginSummary.setHashValue(pluginInfoBO.getHashValue());
    return pluginSummary;
  }

  private static PluginInfo convertPluginInfo(PluginInfoBO pluginInfoBO) {
    PluginInfo pluginInfo = new PluginInfo();
    pluginInfo.setPluginName(pluginInfoBO.getPluginName());
    pluginInfo.setFileData(pluginInfoBO.getFileData());
    pluginInfo.setHashValue(pluginInfoBO.getHashValue());
    return pluginInfo;
  }
}
