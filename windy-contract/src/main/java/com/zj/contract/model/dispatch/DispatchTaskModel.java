package com.zj.contract.model.dispatch;

import com.zj.contract.support.enums.LogType;
import lombok.Data;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * @author guyuelan
 * @since 2023/5/18
 */
@Data
public class DispatchTaskModel {

  /**
   * 执行任务来源Id列表(测试集合Id，流水线Id，用例任务Id)
   * 批量执行测试集时这里是批量勾选的用例Id
   * */
  private List<String> sourceIds;

  /**
   * 执行任务来源名称
   * */
  private String sourceName;

  /**
   * 任务类型{@link LogType}
   * */
  private Integer type;

  /**
   * 触发源头方，如用例任务记录Id、apiId列表
   */
  private List<String> triggerIds;

  /**
   * 任务触发人
   */
  private String user;

  /**
   * 本次运行指定的分支。为空时按流水线原有绑定关系取分支：
   * 主流水线取待发布队列，其余取 bind_branch 的选中分支。
   */
  private String branch;

  /**
   * 本次运行的触发来源，取值见 {@link com.zj.contract.support.enums.PipelineTriggerType}
   */
  private Integer triggerType;

  /**
   * 本次运行的参数覆盖，仅参与节点上下文构建，不写回流水线配置
   */
  private Map<String, Object> paramList;

  /**
   * 运行分支的最新提交信息，运行前由 console 查询后带入
   */
  private String commitId;

  private String commitUser;

  private String commitMessage;

  /**
   * 执行归属的服务ID，系统共享流水线由运行请求显式指定
   */
  private String serviceId;

  /**
   * 本次执行使用的不可变制品ID，预发/生产阶段流水线必传
   */
  private String artifactId;

  /**
   * 本次执行关联的PR记录ID（PR发布流水线）
   */
  private String prId;

  public DispatchTaskModel() {
  }

  /**
   * 单来源任务的便捷入口，绝大多数调度只有一个来源Id
   */
  public DispatchTaskModel(String sourceId, String sourceName, Integer type) {
    this.sourceIds = Collections.singletonList(sourceId);
    this.sourceName = sourceName;
    this.type = type;
  }

  /**
   * 调度执行时按单一来源定位，方法名不带 get 前缀，避免被当作 JSON 属性写出
   */
  public String firstSourceId() {
    return firstOf(sourceIds);
  }

  public String firstTriggerId() {
    return firstOf(triggerIds);
  }

  private static String firstOf(List<String> values) {
    if (Objects.isNull(values) || values.isEmpty()) {
      return null;
    }
    return values.get(0);
  }
}
