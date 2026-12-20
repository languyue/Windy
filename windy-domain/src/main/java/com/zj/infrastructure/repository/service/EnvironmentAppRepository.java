package com.zj.infrastructure.repository.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.service.EnvironmentAppBO;
import com.zj.domain.repository.service.IEnvironmentAppCommandRepository;
import com.zj.infrastructure.entity.po.service.EnvironmentApp;
import com.zj.infrastructure.mapper.service.EnvironmentAppMapper;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;

@Repository
public class EnvironmentAppRepository extends
    ServiceImpl<EnvironmentAppMapper, EnvironmentApp> implements IEnvironmentAppCommandRepository {

  @Override
  public List<EnvironmentAppBO> getAppsByEnvId(String envId) {
    return list(Wrappers.lambdaQuery(EnvironmentApp.class)
        .eq(EnvironmentApp::getEnvId, envId)
        .orderByAsc(EnvironmentApp::getCreateTime)).stream()
        .map(this::convert).collect(Collectors.toList());
  }

  @Override
  public EnvironmentAppBO getApp(String envId, String serviceId) {
    EnvironmentApp app = getOne(Wrappers.lambdaQuery(EnvironmentApp.class)
        .eq(EnvironmentApp::getEnvId, envId)
        .eq(EnvironmentApp::getServiceId, serviceId), false);
    return convert(app);
  }

  @Override
  public Boolean saveApp(EnvironmentAppBO appBO) {
    EnvironmentApp existing = getOne(Wrappers.lambdaQuery(EnvironmentApp.class)
        .eq(EnvironmentApp::getEnvId, appBO.getEnvId())
        .eq(EnvironmentApp::getServiceId, appBO.getServiceId()), false);
    EnvironmentApp entity = OrikaUtil.convert(appBO, EnvironmentApp.class);
    long now = System.currentTimeMillis();
    entity.setUpdateTime(now);
    if (Objects.nonNull(existing)) {
      entity.setId(existing.getId());
      entity.setCreateTime(existing.getCreateTime());
      return updateById(entity);
    }
    entity.setCreateTime(now);
    return save(entity);
  }

  @Override
  public Boolean deleteAppsByEnvId(String envId) {
    return remove(Wrappers.lambdaQuery(EnvironmentApp.class)
        .eq(EnvironmentApp::getEnvId, envId));
  }

  private EnvironmentAppBO convert(EnvironmentApp app) {
    if (Objects.isNull(app)) {
      return null;
    }
    return OrikaUtil.convert(app, EnvironmentAppBO.class);
  }
}
