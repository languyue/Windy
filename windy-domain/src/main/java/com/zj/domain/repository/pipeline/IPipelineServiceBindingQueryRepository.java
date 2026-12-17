package com.zj.domain.repository.pipeline;

import com.zj.domain.entity.bo.pipeline.PipelineServiceBindingBO;

import java.util.List;

/**
 * 服务阶段绑定查询。
 *
 * @author guyuelan
 */
public interface IPipelineServiceBindingQueryRepository {

  /**
   * 查询服务的全部阶段绑定
   *
   * @param serviceId 服务ID
   * @return 绑定列表
   */
  List<PipelineServiceBindingBO> getServiceBindings(String serviceId);

  /**
   * 查询服务某个阶段的绑定
   *
   * @param serviceId 服务ID
   * @param stage     阶段
   * @return 绑定信息，不存在返回 null
   */
  PipelineServiceBindingBO getBinding(String serviceId, String stage);

  /**
   * 按流水线反查绑定，运行时用于合并服务级节点参数
   *
   * @param pipelineId 流水线ID
   * @return 绑定信息，不存在返回 null
   */
  PipelineServiceBindingBO getBindingByPipelineId(String pipelineId);

  /**
   * 查询某阶段的全部服务绑定
   *
   * @param stage 阶段
   * @return 绑定列表
   */
  List<PipelineServiceBindingBO> getBindingsByStage(String stage);
}
