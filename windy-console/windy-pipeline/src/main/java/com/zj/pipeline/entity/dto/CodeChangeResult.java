package com.zj.pipeline.entity.dto;

import lombok.Data;

/**
 * 代码变更创建/删除结果。
 *
 * @author guyuelan
 */
@Data
public class CodeChangeResult {

  /**
   * 变更Id
   */
  private String changeId;

  /**
   * 变更分支
   */
  private String branch;

  /**
   * 本次是否新建了分支；分支已存在时复用，返回 false
   */
  private Boolean branchCreated;
}
