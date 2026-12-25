package com.zj.infrastructure.entity.po.pipeline;

import lombok.Data;

/**
 * 流水线模版。
 *
 * <p>模版是一次完整编排的快照，服务复制后生成自己的流水线，后续模版修改不影响已复制的流水线。
 * stage_list 保存与流水线详情 stageList 同构的 JSON，复制时按节点重新生成 stageId / nodeId。</p>
 *
 * @author guyuelan
 */
@Data
public class PipelineTemplate {

  private Long id;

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
   * 编排JSON，与流水线详情的 stageList 对象同构
   */
  private String stageList;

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
