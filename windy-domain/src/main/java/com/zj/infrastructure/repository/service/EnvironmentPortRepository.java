package com.zj.infrastructure.repository.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.service.EnvironmentPortBO;
import com.zj.domain.repository.service.IEnvironmentPortCommandRepository;
import com.zj.infrastructure.entity.po.service.EnvironmentPort;
import com.zj.infrastructure.mapper.service.EnvironmentPortMapper;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;

@Repository
public class EnvironmentPortRepository extends
    ServiceImpl<EnvironmentPortMapper, EnvironmentPort> implements
    IEnvironmentPortCommandRepository {

  @Override
  public EnvironmentPortBO getPort(String envId, String serviceId) {
    EnvironmentPort port = getOne(Wrappers.lambdaQuery(EnvironmentPort.class)
        .eq(EnvironmentPort::getEnvId, envId)
        .eq(EnvironmentPort::getServiceId, serviceId), false);
    return convert(port);
  }

  @Override
  public List<EnvironmentPortBO> getPortsByEnvId(String envId) {
    return list(Wrappers.lambdaQuery(EnvironmentPort.class)
        .eq(EnvironmentPort::getEnvId, envId)).stream()
        .map(this::convert).collect(Collectors.toList());
  }

  @Override
  public Boolean savePort(EnvironmentPortBO portBO) {
    EnvironmentPort entity = OrikaUtil.convert(portBO, EnvironmentPort.class);
    long now = System.currentTimeMillis();
    entity.setCreateTime(now);
    entity.setUpdateTime(now);
    return save(entity);
  }

  @Override
  public Boolean deletePortsByEnvId(String envId) {
    return remove(Wrappers.lambdaQuery(EnvironmentPort.class)
        .eq(EnvironmentPort::getEnvId, envId));
  }

  private EnvironmentPortBO convert(EnvironmentPort port) {
    if (Objects.isNull(port)) {
      return null;
    }
    return OrikaUtil.convert(port, EnvironmentPortBO.class);
  }
}
