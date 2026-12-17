package com.zj.contract.model.rpc;

import lombok.Data;

/**
 * 插件摘要，客户端定时轮询该结构判断本地插件是否需要更新。
 *
 * <p>列表接口只返回元数据，jar 字节通过 {@code getPluginContent} 按需下载，
 * 避免每轮轮询搬运全部插件内容。</p>
 *
 * @author guyuelan
 * @since 2023/7/17
 */
@Data
public class PluginSummary {

  private String pluginName;

  /**
   * 插件文件内容指纹，客户端据此判断同名插件是否发生了变更
   * */
  private String hashValue;
}
