package com.zj.infrastructure.repository.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.service.EnvironmentRenewLogBO;
import com.zj.domain.repository.service.IEnvironmentRenewLogCommandRepository;
import com.zj.infrastructure.entity.po.service.EnvironmentRenewLog;
import com.zj.infrastructure.mapper.service.EnvironmentRenewLogMapper;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;

@Repository
public class EnvironmentRenewLogRepository extends
    ServiceImpl<EnvironmentRenewLogMapper, EnvironmentRenewLog> implements
    IEnvironmentRenewLogCommandRepository {

  @Override
  public List<EnvironmentRenewLogBO> getRenewLogsByEnvId(String envId) {
    return list(Wrappers.lambdaQuery(EnvironmentRenewLog.class)
        .eq(EnvironmentRenewLog::getEnvId, envId)
        .orderByDesc(EnvironmentRenewLog::getCreateTime)).stream()
        .map(this::convert).collect(Collectors.toList());
  }

  @Override
  public Boolean saveRenewLog(EnvironmentRenewLogBO renewLogBO) {
    EnvironmentRenewLog entity = OrikaUtil.convert(renewLogBO, EnvironmentRenewLog.class);
    if (Objects.isNull(entity.getCreateTime())) {
      entity.setCreateTime(System.currentTimeMillis());
    }
    return save(entity);
  }

  @Override
  public Boolean deleteRenewLogsByEnvId(String envId) {
    return remove(Wrappers.lambdaQuery(EnvironmentRenewLog.class)
        .eq(EnvironmentRenewLog::getEnvId, envId));
  }

  private EnvironmentRenewLogBO convert(EnvironmentRenewLog renewLog) {
    if (Objects.isNull(renewLog)) {
      return null;
    }
    return OrikaUtil.convert(renewLog, EnvironmentRenewLogBO.class);
  }
}
