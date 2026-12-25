package com.zj.auth.contract;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zj.contract.interaction.auth.UserView;
import com.zj.contract.support.json.WireJson;
import org.junit.jupiter.api.Test;

/**
 * 用户对外视图的脱敏约束。
 *
 * @author guyuelan
 */
public class UserViewTest {

  @Test
  void userViewShouldNotContainCredentialFields() {
    UserView view = new UserView();
    view.setUserId("u1");
    view.setUserName("windy");

    String json = WireJson.write(view);

    assertFalse(json.contains("\"password\""), "不得输出密码哈希: " + json);
    assertFalse(json.contains("\"salt\""), "不得输出密码盐: " + json);
    assertTrue(json.contains("\"passwordResetRequired\""), "需要保留重置标记: " + json);
  }
}
