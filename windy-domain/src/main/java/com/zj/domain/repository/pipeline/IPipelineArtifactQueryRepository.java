package com.zj.domain.repository.pipeline;

import com.zj.contract.model.rpc.PageSize;
import com.zj.domain.entity.bo.pipeline.PipelineArtifactBO;

/**
 * 不可变制品读操作，console 查询用。
 *
 * @author guyuelan
 */
public interface IPipelineArtifactQueryRepository {

  /**
   * 分页查询服务下的制品，版本模糊匹配，类型与状态精确过滤
   *
   * @param serviceId 服务ID
   * @param version 版本关键字，为空不过滤
   * @param type 制品类型，为空不过滤
   * @param status 制品状态，为空不过滤
   * @param page 页码，从1开始
   * @param size 每页数量
   * @return 分页结果
   */
  PageSize<PipelineArtifactBO> listArtifacts(String serviceId, String version, String type,
      Integer status, int page, int size);

  /**
   * 按制品ID查询制品
   *
   * @param artifactId 制品ID
   * @return 制品信息，不存在返回 null
   */
  PipelineArtifactBO getArtifact(String artifactId);
}
