package com.zj.contract.model.rpc;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 可用插件目录，客户端据此决定下载哪些插件、删除哪些本地插件。
 *
 * <p>只返回摘要，jar 字节通过 {@code getPluginContent} 按需下载，
 * 避免每轮轮询搬运全部插件内容。</p>
 *
 * @author guyuelan
 * @since 2023/7/17
 */
@Data
public class PluginCatalog {

  /**
   * 是否可以作为本地插件清理的依据。
   *
   * <p>true：master 已完整读取插件目录，plugins 即当前全部可用插件。
   * 此时 plugins 非空则按差集删除本地多余插件，plugins 为空则表示一个可用插件都没有，
   * 本地插件需要全部删除。</p>
   *
   * <p>false：master 未能读取（服务不可达、查询异常），plugins 只是兜底占位，
   * client 只按列表下载，不得删除任何本地插件，等待下一轮重试。</p>
   */
  private boolean cleanAll;

  /**
   * 当前可用的插件摘要
   */
  private List<PluginSummary> plugins = new ArrayList<>();
}
