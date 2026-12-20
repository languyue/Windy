package com.zj.domain.entity.enums;

import lombok.Getter;

/**
 * 项目环境成员角色
 */
@Getter
public enum EnvMemberRole {
  OWNER("OWNER"),
  MEMBER("MEMBER");

  private final String role;

  EnvMemberRole(String role) {
    this.role = role;
  }
}
