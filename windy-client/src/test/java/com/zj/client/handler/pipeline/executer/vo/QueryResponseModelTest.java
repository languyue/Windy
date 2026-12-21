package com.zj.client.handler.pipeline.executer.vo;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

public class QueryResponseModelTest {

  @Test
  void messageFromFixedListShouldStillAllowAppend() {
    QueryResponseModel model = new QueryResponseModel();
    model.setMessage(Arrays.asList("用例执行失败"));

    assertDoesNotThrow(() -> model.addMessage("response value < expect value"));
    assertEquals(Arrays.asList("用例执行失败", "response value < expect value"),
        model.getMessage());
  }
}
