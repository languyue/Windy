package com.zj.domain.repository.pipeline;

import com.zj.contract.model.rpc.PageSize;
import com.zj.domain.entity.bo.pipeline.PipelineTemplateBO;

/**
 * 流水线模版查询。
 *
 * @author guyuelan
 */
public interface IPipelineTemplateQueryRepository {

  /**
   * 获取模版详情（含 stageList）
   *
   * @param templateId 模版ID
   * @return 模版信息
   */
  PipelineTemplateBO getTemplate(String templateId);

  /**
   * 分页查询模版列表（不返回 stageList，只返回阶段数量）
   *
   * @param name  模版名称模糊匹配
   * @param stage 适用阶段
   * @param page  页码，从1开始
   * @param size  每页数量
   * @return 分页结果
   */
  PageSize<PipelineTemplateBO> listTemplates(String name, String stage, int page, int size);
}
