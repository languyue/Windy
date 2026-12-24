package com.zj.pipeline.entity.dto;

import lombok.Data;

import javax.validation.constraints.NotBlank;

/**
 * 创建PR请求参数。
 *
 * @author guyuelan
 */
@Data
public class PrCreateDto {

  /**
   * 服务ID
   */
  @NotBlank(message = "serviceId不能为空")
  private String serviceId;

  /**
   * 关联代码变更ID，用于生成PR标题与描述模板
   */
  private String changeId;

  /**
   * 源分支，为空时取代码变更分支
   */
  private String sourceBranch;

  /**
   * 目标分支，为空时取服务主干分支
   */
  private String targetBranch;

  /**
   * PR标题，为空时取变更名称
   */
  private String title;

  /**
   * PR描述，无关联变更时使用
   */
  private String description;

  /**
   * 要求CR人数，默认1，取值1~5
   */
  private Integer requiredCrCount;

  /**
   * 合并后创建tag，默认false
   */
  private Boolean createTag;

  /**
   * 合并后删除源分支，默认false
   */
  private Boolean deleteSourceBranch;
}
