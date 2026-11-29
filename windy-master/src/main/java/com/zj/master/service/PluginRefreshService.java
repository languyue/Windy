package com.zj.master.service;

import com.zj.contract.port.IClientInvoker;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 插件变更后的运行面扇出。
 *
 * <p>console 启用/删除插件后只负责告知 master，由 master 统一把
 * “立即拉取一次插件”的指令广播给所有在线 client。扇出在
 * {@link IClientInvoker#refreshPlugins()} 内部异步执行，本方法只表达 master 已受理，
 * 不代表所有 client 都已完成刷新——未收到指令的 client 由定时轮询兜底。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Service
public class PluginRefreshService {

  private final IClientInvoker clientInvoker;

  public PluginRefreshService(IClientInvoker clientInvoker) {
    this.clientInvoker = clientInvoker;
  }

  public boolean refreshClients() {
    clientInvoker.refreshPlugins();
    log.info("plugin refresh command accepted, fan out to online clients async");
    return true;
  }
}
