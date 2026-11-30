package com.zj.domain.repository.feature;

import com.zj.domain.entity.bo.feature.PluginInfoBO;
import java.util.List;

/**
* @author guyuelan
* @since 2023/7/14
*/
public interface IPluginQueryRepository {

  /**
  * 获取所有插件
  * @return 插件列表
  */
  List<PluginInfoBO> getAllPlugins();

  /**
  * 按插件名获取单个可用插件，包含插件文件内容
  * @param pluginName 插件文件名
  * @return 插件信息，不存在或不可用时返回null
  */
  PluginInfoBO getPluginByName(String pluginName);

}
