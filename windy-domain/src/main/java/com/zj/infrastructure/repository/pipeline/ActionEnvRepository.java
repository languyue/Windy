package com.zj.infrastructure.repository.pipeline;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.pipeline.ActionEnvBO;
import com.zj.domain.entity.bo.pipeline.ActionEnvVarBO;
import com.zj.domain.repository.pipeline.IActionEnvCommandRepository;
import com.zj.infrastructure.entity.po.pipeline.ActionEnv;
import com.zj.infrastructure.entity.po.pipeline.ActionEnvVariable;
import com.zj.infrastructure.mapper.pipeline.ActionEnvMapper;
import com.zj.infrastructure.mapper.pipeline.ActionEnvVariableMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * @author guyuelan
 */
@Repository
public class ActionEnvRepository extends ServiceImpl<ActionEnvMapper, ActionEnv>
    implements IActionEnvCommandRepository {

  private final ActionEnvVariableMapper variableMapper;

  public ActionEnvRepository(ActionEnvVariableMapper variableMapper) {
    this.variableMapper = variableMapper;
  }

  @Override
  public List<ActionEnvBO> getEnvs() {
    return list(Wrappers.lambdaQuery(ActionEnv.class)
        .orderByDesc(ActionEnv::getCreateTime)).stream()
        .map(this::convertEnv).collect(Collectors.toList());
  }

  @Override
  public ActionEnvBO getEnv(String envId) {
    ActionEnv env = getOne(Wrappers.lambdaQuery(ActionEnv.class)
        .eq(ActionEnv::getEnvId, envId), false);
    return convertEnv(env);
  }

  @Override
  public List<ActionEnvVarBO> getVariables(String envId) {
    return variableMapper.selectList(Wrappers.lambdaQuery(ActionEnvVariable.class)
        .eq(ActionEnvVariable::getEnvId, envId)
        .orderByAsc(ActionEnvVariable::getCreateTime)).stream()
        .map(this::convertVariable).collect(Collectors.toList());
  }

  @Override
  public ActionEnvVarBO getVariableByKey(String envId, String varKey) {
    ActionEnvVariable variable = variableMapper.selectOne(
        Wrappers.lambdaQuery(ActionEnvVariable.class)
            .eq(ActionEnvVariable::getEnvId, envId)
            .eq(ActionEnvVariable::getVarKey, varKey)
            .last("limit 1"));
    return convertVariable(variable);
  }

  @Override
  public Boolean saveEnv(ActionEnvBO env) {
    ActionEnv entity = OrikaUtil.convert(env, ActionEnv.class);
    long now = System.currentTimeMillis();
    entity.setCreateTime(now);
    entity.setUpdateTime(now);
    return save(entity);
  }

  @Override
  public Boolean updateEnv(ActionEnvBO env) {
    ActionEnv entity = OrikaUtil.convert(env, ActionEnv.class);
    entity.setUpdateTime(System.currentTimeMillis());
    return update(entity, Wrappers.lambdaUpdate(ActionEnv.class)
        .eq(ActionEnv::getEnvId, env.getEnvId()));
  }

  @Override
  public Boolean deleteEnv(String envId) {
    return remove(Wrappers.lambdaQuery(ActionEnv.class).eq(ActionEnv::getEnvId, envId));
  }

  @Override
  public Boolean saveVariable(ActionEnvVarBO variable) {
    ActionEnvVariable entity = OrikaUtil.convert(variable, ActionEnvVariable.class);
    long now = System.currentTimeMillis();
    entity.setCreateTime(now);
    entity.setUpdateTime(now);
    return variableMapper.insert(entity) > 0;
  }

  @Override
  public Boolean updateVariable(ActionEnvVarBO variable) {
    ActionEnvVariable entity = OrikaUtil.convert(variable, ActionEnvVariable.class);
    entity.setUpdateTime(System.currentTimeMillis());
    return variableMapper.update(entity, Wrappers.lambdaUpdate(ActionEnvVariable.class)
        .eq(ActionEnvVariable::getEnvId, variable.getEnvId())
        .eq(ActionEnvVariable::getVariableId, variable.getVariableId())) > 0;
  }

  @Override
  public Boolean deleteVariable(String envId, String variableId) {
    return variableMapper.delete(Wrappers.lambdaUpdate(ActionEnvVariable.class)
        .eq(ActionEnvVariable::getEnvId, envId)
        .eq(ActionEnvVariable::getVariableId, variableId)) > 0;
  }

  @Override
  public Boolean deleteVariablesByEnvId(String envId) {
    return variableMapper.delete(Wrappers.lambdaUpdate(ActionEnvVariable.class)
        .eq(ActionEnvVariable::getEnvId, envId)) > 0;
  }

  private ActionEnvBO convertEnv(ActionEnv env) {
    return Objects.isNull(env) ? null : OrikaUtil.convert(env, ActionEnvBO.class);
  }

  private ActionEnvVarBO convertVariable(ActionEnvVariable variable) {
    return Objects.isNull(variable) ? null : OrikaUtil.convert(variable, ActionEnvVarBO.class);
  }
}
