package com.zj.domain.entity.bo.pipeline;

import lombok.Data;

import java.util.List;

/**
 * 流水线模版。
 *
 * <p>模版的 stageList 与流水线详情的 stageList 同构，stageId / nodeId 只在模版内部用于渲染，
 * 复制到服务时全部重新生成。</p>
 *
 * @author guyuelan
 */
@Data
public class PipelineTemplateBO {

  /**
   * 模版Id
   */
  private String templateId;

  /**
   * 模版名称
   */
  private String templateName;

  /**
   * 适用阶段 dev/staging/prod/common
   */
  private String stage;

  /**
   * 模版说明
   */
  private String description;

  /**
   * 编排内容，列表查询时不返回
   */
  private List<PipelineStageBO> stageList;

  /**
   * 阶段数量，列表展示用
   */
  private Integer stageCount;

  /**
   * 被复制次数
   */
  private Integer copyCount;

  /**
   * 创建人ID
   */
  private String createUser;

  /**
   * 创建人名称
   */
  private String createUserName;

  /**
   * 创建时间
   */
  private Long createTime;

  /**
   * 更新时间
   */
  private Long updateTime;
}
