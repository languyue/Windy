package com.zj.contract.model.pipeline.node;

import com.zj.contract.model.pipeline.CompareParameter;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;
import java.util.Map;

/**
 * @author guyuelan
 * @since 2022/6/15
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RefreshContext {

  private String url;

  private CompareParameter loopExpression;

  private Map<String, String> headers;

  private List<CompareParameter> compareConfig;

  /**
   * 运行记录Id，client 触发节点后回填，用于轮询任务状态；master 下发时不填。
   * */
  private String recordId;
}
