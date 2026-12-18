package com.zj.contract.interaction.metric;

import java.util.List;

/**
 * 流水线执行数据只读查询端口。
 *
 * <p>由流水线域提供实现，供效能指标域聚合部署、构建、失败节点等指标，
 * 效能指标域不直接依赖流水线域的仓储与领域模型。</p>
 *
 * @author guyuelan
 */
public interface IMetricPipelineReader {

  /**
   * 查询时间范围内的流水线执行记录
   *
   * @param startTime 开始时间（毫秒，含）
   * @param endTime   结束时间（毫秒，不含）
   * @return 执行记录视图列表
   */
  List<PipelineRunView> listPipelineRuns(long startTime, long endTime);

  /**
   * 统计时间范围内执行失败的节点次数
   *
   * @param startTime 开始时间（毫秒，含）
   * @param endTime   结束时间（毫秒，不含）
   * @return 节点失败次数列表，按失败次数降序
   */
  List<NodeFailureView> countFailedNodes(long startTime, long endTime);
}
