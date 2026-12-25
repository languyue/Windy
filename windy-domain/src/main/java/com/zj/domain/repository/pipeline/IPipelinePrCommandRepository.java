package com.zj.domain.repository.pipeline;

import com.zj.domain.entity.bo.pipeline.PipelinePrBO;
import com.zj.domain.repository.marker.ConfigCommandRepository;

/**
 * PR发布记录写接口，PR数据由console的Git集成写入。
 *
 * @author guyuelan
 */
public interface IPipelinePrCommandRepository extends IPipelinePrQueryRepository,
    ConfigCommandRepository {

  /**
   * 保存PR记录
   *
   * @param pr PR记录
   * @return 是否成功
   */
  boolean savePr(PipelinePrBO pr);

  /**
   * 按prId更新PR记录的非空字段
   *
   * @param pr PR记录
   * @return 是否成功
   */
  boolean updatePr(PipelinePrBO pr);
}
