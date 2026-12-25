package com.zj.client.rest;

import com.zj.client.schedule.PluginLoadSchedule;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.ResponseMeta;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 插件刷新入口，由 master 在插件可用性变更后广播调用。
 *
 * <p>这里只投递一次拉取请求并立即返回，真正的下载与类加载在
 * 插件的独立线程池中执行，不占用 master 的调用线程。</p>
 *
 * @author guyuelan
 */
@RestController
@RequestMapping("/v1/client/plugins")
public class PluginRefreshRest {

  private final PluginLoadSchedule pluginLoadSchedule;

  public PluginRefreshRest(PluginLoadSchedule pluginLoadSchedule) {
    this.pluginLoadSchedule = pluginLoadSchedule;
  }

  /**
   * 立即拉取一次插件，返回 false 表示已有刷新在进行中，本次请求已被合并
   */
  @PostMapping("/refresh")
  public ResponseMeta<Boolean> refresh() {
    return new ResponseMeta<>(ErrorCode.SUCCESS, pluginLoadSchedule.refreshAsync());
  }
}
