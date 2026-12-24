package com.zj.pipeline.entity.dto;

import com.zj.contract.model.pipeline.ActionDefinition;
import lombok.Data;

/**
 * Action 连接测试请求。
 *
 * @author guyuelan
 */
@Data
public class ActionTestRequest {

  /**
   * 覆盖定义中的调用环境Id
   */
  private String envId;

  /**
   * 待测试的 Action 定义
   */
  private ActionDefinition definition;
}
