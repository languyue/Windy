package com.zj.infrastructure.repository.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.service.EnvironmentMemberBO;
import com.zj.domain.repository.service.IEnvironmentMemberCommandRepository;
import com.zj.infrastructure.entity.po.service.EnvironmentMember;
import com.zj.infrastructure.mapper.service.EnvironmentMemberMapper;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;

@Repository
public class EnvironmentMemberRepository extends
    ServiceImpl<EnvironmentMemberMapper, EnvironmentMember> implements
    IEnvironmentMemberCommandRepository {

  @Override
  public List<EnvironmentMemberBO> getMembersByEnvId(String envId) {
    return list(Wrappers.lambdaQuery(EnvironmentMember.class)
        .eq(EnvironmentMember::getEnvId, envId)
        .orderByAsc(EnvironmentMember::getCreateTime)).stream()
        .map(this::convert).collect(Collectors.toList());
  }

  @Override
  public EnvironmentMemberBO getMember(String envId, String userId) {
    EnvironmentMember member = getOne(Wrappers.lambdaQuery(EnvironmentMember.class)
        .eq(EnvironmentMember::getEnvId, envId)
        .eq(EnvironmentMember::getUserId, userId), false);
    return convert(member);
  }

  @Override
  public Boolean saveMember(EnvironmentMemberBO member) {
    EnvironmentMember entity = OrikaUtil.convert(member, EnvironmentMember.class);
    if (Objects.isNull(entity.getCreateTime())) {
      entity.setCreateTime(System.currentTimeMillis());
    }
    return save(entity);
  }

  @Override
  public Boolean updateMemberRole(String envId, String userId, String role) {
    return update(Wrappers.lambdaUpdate(EnvironmentMember.class)
        .set(EnvironmentMember::getRole, role)
        .eq(EnvironmentMember::getEnvId, envId)
        .eq(EnvironmentMember::getUserId, userId));
  }

  @Override
  public Boolean deleteMember(String envId, String userId) {
    return remove(Wrappers.lambdaQuery(EnvironmentMember.class)
        .eq(EnvironmentMember::getEnvId, envId)
        .eq(EnvironmentMember::getUserId, userId));
  }

  @Override
  public Boolean deleteMembersByEnvId(String envId) {
    return remove(Wrappers.lambdaQuery(EnvironmentMember.class)
        .eq(EnvironmentMember::getEnvId, envId));
  }

  private EnvironmentMemberBO convert(EnvironmentMember member) {
    if (Objects.isNull(member)) {
      return null;
    }
    return OrikaUtil.convert(member, EnvironmentMemberBO.class);
  }
}
