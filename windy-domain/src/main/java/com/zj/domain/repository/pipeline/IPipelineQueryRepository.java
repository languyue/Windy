package com.zj.domain.repository.pipeline;

import com.zj.domain.entity.bo.pipeline.PipelineBO;
import java.util.List;

/**
* @author guyuelan
* @since 2023/5/15
*/
public interface IPipelineQueryRepository {

  /**
  * 获取流水线
  * @param pipelineId 流水线ID
  * @return 流水线信息
  */
  PipelineBO getPipeline(String pipelineId);

  /**
  * 获取服务流水线
  * @param serviceId 服务ID
  * @return 流水线列表
  */
  List<PipelineBO> getServicePipelines(String serviceId);

  /**
  * 获取发布类型流水线
  * @param serviceId 服务ID
  * @return 流水线信息
  */
  PipelineBO getPublishPipeline(String serviceId);

  /**
  * 获取定时流水线
  * @return 流水线列表
  */
  List<PipelineBO> getSchedulePipelines();

  /**
  * 获取阶段全局默认流水线
  * @param stage 阶段 staging/prod
  * @return 流水线信息，未配置返回 null
  */
  PipelineBO getSystemPipeline(String stage);

  /**
  * 获取服务在某阶段的流水线列表
  * @param serviceId 服务ID
  * @param stage 阶段
  * @return 流水线列表
  */
  List<PipelineBO> getServiceStagePipelines(String serviceId, String stage);

  /**
  * 获取应用专用流水线列表
  * @param stage 阶段，为空不过滤
  * @param serviceId 服务ID，为空不过滤
  * @return 流水线列表
  */
  List<PipelineBO> listDedicatedPipelines(String stage, String serviceId);

}
