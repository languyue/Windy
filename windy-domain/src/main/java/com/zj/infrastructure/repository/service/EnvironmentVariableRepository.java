package com.zj.infrastructure.repository.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.service.EnvironmentVariableBO;
import com.zj.domain.repository.service.IEnvironmentVariableCommandRepository;
import com.zj.infrastructure.entity.po.service.EnvironmentVariable;
import com.zj.infrastructure.mapper.service.EnvironmentVariableMapper;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;

@Repository
public class EnvironmentVariableRepository extends
    ServiceImpl<EnvironmentVariableMapper, EnvironmentVariable> implements
    IEnvironmentVariableCommandRepository {

  @Override
  public List<EnvironmentVariableBO> getVariablesByEnvId(String envId) {
    return list(Wrappers.lambdaQuery(EnvironmentVariable.class)
        .eq(EnvironmentVariable::getEnvId, envId)
        .orderByAsc(EnvironmentVariable::getCreateTime)).stream()
        .map(this::convert).collect(Collectors.toList());
  }

  @Override
  public EnvironmentVariableBO getVariable(String envId, String variableId) {
    EnvironmentVariable variable = getOne(Wrappers.lambdaQuery(EnvironmentVariable.class)
        .eq(EnvironmentVariable::getEnvId, envId)
        .eq(EnvironmentVariable::getVariableId, variableId), false);
    return convert(variable);
  }

  @Override
  public EnvironmentVariableBO getVariableByKey(String envId, String varKey) {
    EnvironmentVariable variable = getOne(Wrappers.lambdaQuery(EnvironmentVariable.class)
        .eq(EnvironmentVariable::getEnvId, envId)
        .eq(EnvironmentVariable::getVarKey, varKey), false);
    return convert(variable);
  }

  @Override
  public Boolean saveVariable(EnvironmentVariableBO variable) {
    EnvironmentVariable entity = convertPo(variable);
    long now = System.currentTimeMillis();
    entity.setCreateTime(now);
    entity.setUpdateTime(now);
    return save(entity);
  }

  @Override
  public Boolean updateVariable(EnvironmentVariableBO variable) {
    EnvironmentVariable entity = convertPo(variable);
    entity.setUpdateTime(System.currentTimeMillis());
    return update(entity, Wrappers.lambdaUpdate(EnvironmentVariable.class)
        .eq(EnvironmentVariable::getEnvId, variable.getEnvId())
        .eq(EnvironmentVariable::getVariableId, variable.getVariableId()));
  }

  @Override
  public Boolean deleteVariable(String envId, String variableId) {
    return remove(Wrappers.lambdaQuery(EnvironmentVariable.class)
        .eq(EnvironmentVariable::getEnvId, envId)
        .eq(EnvironmentVariable::getVariableId, variableId));
  }

  @Override
  public Boolean deleteVariablesByEnvId(String envId) {
    return remove(Wrappers.lambdaQuery(EnvironmentVariable.class)
        .eq(EnvironmentVariable::getEnvId, envId));
  }

  private EnvironmentVariableBO convert(EnvironmentVariable variable) {
    if (Objects.isNull(variable)) {
      return null;
    }
    return OrikaUtil.convert(variable, EnvironmentVariableBO.class);
  }

  private EnvironmentVariable convertPo(EnvironmentVariableBO variableBO) {
    return OrikaUtil.convert(variableBO, EnvironmentVariable.class);
  }
}
