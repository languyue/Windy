package com.zj.contract.model.pipeline.node;

import lombok.Data;

/**
 * @author guyuelan
 * @since 2023/5/9
 */
@Data
public class FeatureContext extends RequestContext{

  private String taskId;
}
