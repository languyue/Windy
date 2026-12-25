package com.zj.pipeline.entity.vo;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 仓库信息
 *
 * @author guyuelan
 * @since 2023/7/18
 */
@Data
public class GiteaRepositoryVo {

  private String name;

  @JsonProperty("full_name")
  private String fullName;

  private Permissions permissions;

  @Data
  public static class Permissions {

    private boolean admin;
    private boolean push;
    private boolean pull;

    public boolean checkPermission() {
      return push && pull;
    }
  }
}
