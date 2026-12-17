package com.zj.master.rest;

import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.PluginCatalog;
import com.zj.contract.model.rpc.PluginInfo;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.master.service.PluginRefreshService;
import com.zj.master.service.PluginsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * @author guyuelan
 * @since 2023/7/14
 */
@RestController
@RequestMapping("/v1/devops/master")
public class PluginsRest {

  private final PluginsService pluginsService;
  private final PluginRefreshService pluginRefreshService;

  public PluginsRest(PluginsService pluginsService, PluginRefreshService pluginRefreshService) {
    this.pluginsService = pluginsService;
    this.pluginRefreshService = pluginRefreshService;
  }

  /**
   * 插件目录，client 定时轮询，只含摘要不含文件内容；
   * cleanAll 标识该列表能否作为 client 清理本地插件的依据
   */
  @GetMapping(value = "/plugins")
  public ResponseMeta<PluginCatalog> getPlugins() {
    return new ResponseMeta<>(ErrorCode.SUCCESS, pluginsService.getPluginCatalog());
  }

  /**
   * 单个插件的文件内容，client 仅在本地指纹不一致时按需下载
   */
  @GetMapping(value = "/plugins/{pluginName}")
  public ResponseMeta<PluginInfo> getPluginContent(@PathVariable("pluginName") String pluginName) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, pluginsService.getPluginContent(pluginName));
  }

  /**
   * 插件可用性变更后由 console 触发，master 把刷新指令扇出给所有在线 client
   */
  @PostMapping(value = "/plugins/refresh")
  public ResponseMeta<Boolean> refreshPlugins() {
    return new ResponseMeta<>(ErrorCode.SUCCESS, pluginRefreshService.refreshClients());
  }
}
