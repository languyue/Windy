package com.zj.contract.model.pipeline;

import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * @author guyuelan
 * @since 2022/6/20
 */
@Data
public class ConfigDetail {
  /**
   * 执行的动作Id
   * */
  private String actionId;

  private Map<String, Object> paramList;

  /**
   * node执行的参数
   * */
  private List<CompareParameter> compareInfo;
}
