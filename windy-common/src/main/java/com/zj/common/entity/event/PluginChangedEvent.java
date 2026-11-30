package com.zj.common.entity.event;

import java.io.Serializable;
import lombok.Data;

/**
 * 插件可用性发生变化的进程内事件。
 *
 * <p>feature 域只宣告"哪个插件发生了什么变更"，如何让运行面的 client 感知
 * 由监听方决定；feature 域不直接依赖 client 实例列表。</p>
 *
 * @author guyuelan
 */
@Data
public class PluginChangedEvent implements Serializable {

  /**
   * 变更来源，仅用于日志排查：enable/delete。
   * 事件不携带具体插件，因为监听方拿到的是全量摘要列表，逐条告知没有意义
   */
  private String reason;
}
