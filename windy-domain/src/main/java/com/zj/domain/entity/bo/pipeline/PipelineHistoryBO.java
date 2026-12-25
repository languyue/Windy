package com.zj.domain.entity.bo.pipeline;

import com.zj.contract.model.pipeline.PipelineConfig;
import java.util.List;
import lombok.Data;
import javax.validation.constraints.NotEmpty;

/**
 * @author guyuelan
 * @since 2021/10/15
 */
@Data
public class PipelineHistoryBO {

  /**
   * 流水线Id
   * */
  @NotEmpty
  private String pipelineId;

  /**
   * 执行归属的服务ID，系统共享流水线按服务隔离历史
   */
  private String serviceId;

  /**
   * 流水线归属 system=全局默认 service=服务或应用专用
   */
  private String scope;

  /**
   * 适用阶段 dev/staging/prod，手工流水线为空
   */
  private String stage;

  /**
   * 关联PR记录Id
   */
  private String prId;

  /**
   * 历史ID
   */
  private String historyId;

  /**
   * 流水线名称
   * */
  @NotEmpty
  private String pipelineName;

  /**
   * 流水线执行的分支
   * */
  @NotEmpty
  private String branch;

  /**
   * 流水线配置
   * */
  private PipelineConfig pipelineConfig;

  /**
   * 流水线结果
   * */
  @NotEmpty
  private Integer pipelineStatus;

  /**
   * 执行人
   * */
  private String executor;

  /**
   * 执行人展示名称（昵称优先），查询时回填
   * */
  private String executorName;

  /**
   * 运行分支的提交ID
   * */
  private String commitId;

  /**
   * 提交人
   * */
  private String commitUser;

  /**
   * 提交说明
   * */
  private String commitMessage;

  /**
   * 当前或最后执行的阶段ID
   * */
  private String currentStageId;

  /**
   * 当前或最后执行的阶段名称，列表展示用
   * */
  private String currentStageName;

  /**
   * 阶段总数与已完成的阶段数，列表展示用
   * */
  private Integer stageTotal;

  private Integer stageDone;

  /**
   * 执行时的阶段与节点拓扑快照，历史进度按该快照聚合，不受后续编排变更影响
   * */
  private List<PipelineStageSnapshot> stageSnapshots;

  /**
   * 构建产出的制品ID
   * */
  private String artifactId;

  /**
   * 制品版本
   * */
  private String artifactVersion;

  /**
   * 制品类型 JAR/IMAGE/DIST
   * */
  private String artifactType;

  /**
   * 制品校验和
   * */
  private String artifactDigest;

  /**
   * 运行开始时间
   * */
  private Long startTime;

  /**
   * 运行结束时间
   * */
  private Long endTime;

  /**
   * 运行耗时(毫秒)
   * */
  private Long duration;

  /**
   * 触发来源，取值见 {@link com.zj.contract.support.enums.PipelineTriggerType}
   * */
  private Integer triggerType;

  /**
   * 创建时间
   * */
  private Long createTime;

  /**
   * 修改时间
   */
  private Long updateTime;


  public static void main(String[] args) {
    //所有业务总入口
    /*
    * 包装一个Access入口类
    * try
    * 1 设置上下文
    * 2 前置处理，如果需要
    * 3 调用业务处理Bizhandler
    * catch
    *  异常处理，以及大典
    *
    * finally
    * 设置业务类型、以及其他打点日志、设置业务处理市场
    *
    * Bizhandler(可在任意业务流程节点添加指标)
    * 业务处理开始
    * 添加日志指标
    * ...
    *
    * 添加日志指标
    * ....
    *
    * */

  }
}
