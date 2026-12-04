package com.zj.domain.repository.pipeline;

import com.zj.domain.entity.bo.pipeline.PipelineTemplateBO;

/**
 * 流水线模版写操作。
 *
 * @author guyuelan
 */
public interface IPipelineTemplateCommandRepository extends IPipelineTemplateQueryRepository {

  /**
   * 创建模版
   *
   * @param template 模版信息
   * @return 是否成功
   */
  boolean createTemplate(PipelineTemplateBO template);

  /**
   * 更新模版，整体覆盖 stageList
   *
   * @param template 模版信息
   * @return 是否成功
   */
  boolean updateTemplate(PipelineTemplateBO template);

  /**
   * 删除模版
   *
   * @param templateId 模版ID
   * @return 是否成功
   */
  boolean deleteTemplate(String templateId);

  /**
   * 复制次数原子自增
   *
   * @param templateId 模版ID
   * @return 是否成功
   */
  boolean increaseCopyCount(String templateId);
}
