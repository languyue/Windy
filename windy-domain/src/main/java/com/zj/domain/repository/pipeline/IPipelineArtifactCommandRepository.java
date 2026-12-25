package com.zj.domain.repository.pipeline;

import com.zj.domain.entity.bo.pipeline.PipelineArtifactBO;
import com.zj.domain.repository.marker.RuntimeCommandRepository;

/**
 * 不可变制品写操作，唯一写 owner 是 windy-master。
 *
 * @author guyuelan
 */
public interface IPipelineArtifactCommandRepository extends IPipelineArtifactQueryRepository,
    RuntimeCommandRepository {

  /**
   * 保存制品
   *
   * @param artifact 制品信息
   * @return 是否成功
   */
  boolean saveArtifact(PipelineArtifactBO artifact);

  /**
   * 更新制品状态
   *
   * @param artifactId 制品ID
   * @param status 制品状态 1可用 2构建中 3构建失败 4已废弃
   * @return 是否成功
   */
  boolean updateArtifactStatus(String artifactId, Integer status);
}
