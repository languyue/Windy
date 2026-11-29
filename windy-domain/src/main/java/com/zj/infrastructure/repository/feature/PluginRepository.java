package com.zj.infrastructure.repository.feature;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.feature.PluginInfoBO;
import com.zj.domain.entity.enums.SourceStatus;
import com.zj.infrastructure.entity.po.feature.PluginInfo;
import com.zj.infrastructure.mapper.feature.PluginInfoMapper;
import com.zj.domain.repository.feature.IPluginCommandRepository;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Repository;

@Repository
public class PluginRepository extends ServiceImpl<PluginInfoMapper, PluginInfo> implements
    IPluginCommandRepository {

  @Override
  public List<PluginInfoBO> getAllPlugins() {
    // 列表只取元数据列，插件内容属于大字段，由按需下载接口单独查询
    List<PluginInfo> list = list(Wrappers.lambdaQuery(PluginInfo.class)
        .select(PluginInfo::getId, PluginInfo::getPluginName, PluginInfo::getPluginId,
            PluginInfo::getStatus, PluginInfo::getPluginType, PluginInfo::getHashValue)
        .eq(PluginInfo::getStatus, SourceStatus.AVAILABLE.getType()));
    return OrikaUtil.convertList(list, PluginInfoBO.class);
  }

  @Override
  public PluginInfoBO getPluginByName(String pluginName) {
    //同名插件可能有历史版本，只要一条，且内容是 BLOB，不能一次拉多条
    PluginInfo plugin = getOne(Wrappers.lambdaQuery(PluginInfo.class)
        .eq(PluginInfo::getPluginName, pluginName)
        .eq(PluginInfo::getStatus, SourceStatus.AVAILABLE.getType())
        .last("limit 1"));
    return Objects.isNull(plugin) ? null : OrikaUtil.convert(plugin, PluginInfoBO.class);
  }

  @Override
  public boolean addPlugin(PluginInfoBO pluginInfo) {
    PluginInfo plugin = OrikaUtil.convert(pluginInfo, PluginInfo.class);
    plugin.setCreateTime(System.currentTimeMillis());
    plugin.setUpdateTime(System.currentTimeMillis());
    return save(plugin);
  }

  @Override
  public boolean deletePlugin(String pluginId) {
    return remove(Wrappers.lambdaQuery(PluginInfo.class).eq(PluginInfo::getPluginId, pluginId));
  }

  @Override
  public boolean enablePluginStatus(String pluginId) {
    PluginInfo pluginInfo = new PluginInfo();
    pluginInfo.setPluginId(pluginId);
    pluginInfo.setUpdateTime(System.currentTimeMillis());
    pluginInfo.setStatus(SourceStatus.AVAILABLE.getType());
    return update(pluginInfo,
        Wrappers.lambdaQuery(PluginInfo.class).eq(PluginInfo::getPluginId, pluginId));
  }
}
