package com.zj.pipeline.entity.dto;

import com.zj.domain.entity.bo.pipeline.PipelineStageBO;
import lombok.Data;

import javax.validation.constraints.NotEmpty;
import javax.validation.constraints.Size;
import java.util.List;

/**
 * 流水线模版请求体。
 *
 * <p>更新时整体覆盖 stageList，stageId 由模版内部维护，复制到服务时重新生成。</p>
 *
 * @author guyuelan
 */
@Data
public class PipelineTemplateDto {

  /**
   * 模版Id，更新时必填
   */
  private String templateId;

  /**
   * 模版名称
   */
  @NotEmpty(message = "模版名称不能为空")
  @Size(max = 128, message = "模版名称长度不能超过128")
  private String templateName;

  /**
   * 适用阶段 dev/staging/prod/common，为空时按 common 处理
   */
  private String stage;

  /**
   * 模版说明
   */
  @Size(max = 512, message = "模版说明长度不能超过512")
  private String description;

  /**
   * 编排内容，与流水线详情 stageList 同构
   */
  @NotEmpty(message = "模版编排不能为空")
  private List<PipelineStageBO> stageList;
}
