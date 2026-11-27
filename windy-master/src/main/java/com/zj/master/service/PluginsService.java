package com.zj.master.service;

import com.zj.contract.rpc.PluginInfo;
import com.zj.domain.entity.bo.feature.PluginInfoBO;
import com.zj.domain.repository.feature.IPluginQueryRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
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
   * 领域 BO 的 id/status/时间戳不外泄，避免 BO 字段变更变成隐式的线协议变更
   */
  public List<PluginInfo> getPlugins() {
    List<PluginInfoBO> plugins = Optional.ofNullable(pluginRepository.getAllPlugins())
        .orElseGet(Collections::emptyList);
    return plugins.stream().map(PluginsService::convertPluginInfo).collect(Collectors.toList());
  }

  private static PluginInfo convertPluginInfo(PluginInfoBO pluginInfoBO) {
    PluginInfo pluginInfo = new PluginInfo();
    pluginInfo.setPluginName(pluginInfoBO.getPluginName());
    pluginInfo.setFileData(pluginInfoBO.getFileData());
    pluginInfo.setHashValue(pluginInfoBO.getHashValue());
    return pluginInfo;
  }
}
