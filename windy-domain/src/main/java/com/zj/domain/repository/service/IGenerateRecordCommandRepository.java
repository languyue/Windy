package com.zj.domain.repository.service;

import com.zj.domain.entity.bo.service.GenerateRecordBO;
import java.util.List;
import com.zj.domain.repository.marker.RuntimeCommandRepository;


/**
 * @author guyuelan
 */
public interface IGenerateRecordCommandRepository extends IGenerateRecordQueryRepository, RuntimeCommandRepository {

  /**
  * 创建二方包生成记录
  * @param generateRecordBO 生成记录
  * @return 是否成功
  */
  boolean create(GenerateRecordBO generateRecordBO);

  /**
  * 更新二方包生成记录
  * @param generateRecordBO 生成记录
  * @return 是否成功
  */
  boolean update(GenerateRecordBO generateRecordBO);

  /**
  * 删除二方包生成记录
  * @param recordId 记录ID
  * @return 是否成功
  */
  boolean delete(String recordId);

}
