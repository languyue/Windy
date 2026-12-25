package com.zj.infrastructure.repository.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.service.EnvironmentDeployRecordBO;
import com.zj.domain.repository.service.IEnvironmentDeployRecordCommandRepository;
import com.zj.infrastructure.entity.po.service.EnvironmentDeployRecord;
import com.zj.infrastructure.mapper.service.EnvironmentDeployRecordMapper;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;

@Repository
public class EnvironmentDeployRecordRepository extends
    ServiceImpl<EnvironmentDeployRecordMapper, EnvironmentDeployRecord> implements
    IEnvironmentDeployRecordCommandRepository {

  @Override
  public List<EnvironmentDeployRecordBO> getRecordsByEnvId(String envId) {
    return list(Wrappers.lambdaQuery(EnvironmentDeployRecord.class)
        .eq(EnvironmentDeployRecord::getEnvId, envId)
        .orderByDesc(EnvironmentDeployRecord::getCreateTime)).stream()
        .map(this::convert).collect(Collectors.toList());
  }

  @Override
  public EnvironmentDeployRecordBO getRecordByRecordId(String recordId) {
    EnvironmentDeployRecord record = getOne(Wrappers.lambdaQuery(EnvironmentDeployRecord.class)
        .eq(EnvironmentDeployRecord::getRecordId, recordId), false);
    return convert(record);
  }

  @Override
  public Boolean saveRecord(EnvironmentDeployRecordBO recordBO) {
    EnvironmentDeployRecord entity = OrikaUtil.convert(recordBO, EnvironmentDeployRecord.class);
    if (Objects.isNull(entity.getCreateTime())) {
      entity.setCreateTime(System.currentTimeMillis());
    }
    return save(entity);
  }

  @Override
  public Boolean deleteRecordsByEnvId(String envId) {
    return remove(Wrappers.lambdaQuery(EnvironmentDeployRecord.class)
        .eq(EnvironmentDeployRecord::getEnvId, envId));
  }

  private EnvironmentDeployRecordBO convert(EnvironmentDeployRecord record) {
    if (Objects.isNull(record)) {
      return null;
    }
    return OrikaUtil.convert(record, EnvironmentDeployRecordBO.class);
  }
}
