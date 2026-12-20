package com.zj.pipeline.entity.dto;

import lombok.Data;

import java.util.Map;

/**
 * 流水线运行参数。
 *
 * <p>不传请求体时行为与改造前一致：分支取流水线绑定的选中分支。</p>
 *
 * @author guyuelan
 */
@Data
public class PipelineExecuteDto {

  /**
   * 本次运行指定的分支，为空时取流水线绑定分支
   */
  private String branch;

  /**
   * 执行归属的服务ID，系统共享流水线必填
   */
  private String serviceId;

  /**
   * 预发/生产阶段流水线运行使用的不可变制品ID
   */
  private String artifactId;

  /**
   * 本次运行的参数覆盖，仅参与节点上下文构建
   */
  private Map<String, Object> paramList;
}
