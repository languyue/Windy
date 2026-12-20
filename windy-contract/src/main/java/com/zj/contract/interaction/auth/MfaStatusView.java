package com.zj.contract.interaction.auth;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 两步验证状态视图。
 *
 * @author guyuelan
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MfaStatusView {

  /**
   * 是否已启用两步验证
   */
  private Boolean enabled;
}
