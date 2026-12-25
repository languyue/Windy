package com.zj.domain.repository.pipeline;

import com.zj.domain.entity.bo.pipeline.PipelineServiceBindingBO;

/**
 * 服务阶段绑定写操作。
 *
 * @author guyuelan
 */
public interface IPipelineServiceBindingCommandRepository extends IPipelineServiceBindingQueryRepository {

  /**
   * 保存绑定，按 serviceId + stage 覆盖
   *
   * @param binding 绑定信息
   * @return 是否成功
   */
  boolean saveBinding(PipelineServiceBindingBO binding);

  /**
   * 删除流水线关联的绑定，流水线删除时调用
   *
   * @param pipelineId 流水线ID
   * @return 是否成功
   */
  boolean deleteByPipelineId(String pipelineId);
}
