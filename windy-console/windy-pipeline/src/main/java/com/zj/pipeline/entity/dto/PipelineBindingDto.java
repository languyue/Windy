package com.zj.pipeline.entity.dto;

import com.zj.domain.entity.bo.pipeline.NodeParamOverride;
import lombok.Data;

import javax.validation.constraints.NotEmpty;
import java.util.List;

/**
 * 服务阶段绑定请求体。
 *
 * <p>nodeParams 整存整取，前端每次提交完整数组；stageId 不存在的条目由后端忽略。</p>
 *
 * @author guyuelan
 */
@Data
public class PipelineBindingDto {

  /**
   * 阶段 dev/staging/prod
   */
  @NotEmpty(message = "阶段不能为空")
  private String stage;

  /**
   * 该阶段使用的流水线
   */
  @NotEmpty(message = "流水线Id不能为空")
  private String pipelineId;

  /**
   * 节点参数覆盖，为空表示清空该阶段的覆盖
   */
  private List<NodeParamOverride> nodeParams;
}
