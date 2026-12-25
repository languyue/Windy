package com.zj.contract.rpc;

import com.zj.contract.model.rpc.command.ApproveCommand;
import com.zj.contract.model.rpc.command.PipelineHistoryCommand;
import com.zj.contract.model.rpc.command.PrNodeSyncCommand;
import com.zj.contract.model.rpc.command.TaskRecordCommand;

import java.util.List;

/**
 * console 向 master 下发的运行态命令。
 *
 * 运行态域（node_record、approval_request、pipeline_history、task_record、feature_history）只允许
 * master 写，console 需要改变这些表时必须走这里的命令，不能直接注入运行态的 CommandRepository。
 *
 * <p>跨 JVM 协议：调用方是 console，实现方是 master 的 MasterCommandRest。</p>
 *
 * @author guyuelan
 */
public interface IMasterCommand {

    /**
     * 提交审批结论：master 落审批工单并推进节点状态
     */
    boolean approveNode(ApproveCommand command);

    /**
     * 新建一条流水线执行历史，返回历史ID
     */
    String createPipelineHistory(PipelineHistoryCommand command);

    /**
     * 为一次临时批量执行创建任务记录，返回记录ID
     */
    String createTaskRecord(TaskRecordCommand command);

    /**
     * 删除流水线的所有执行历史
     */
    boolean deletePipelineHistory(String pipelineId);

    /**
     * 删除指定节点的执行记录
     */
    boolean deleteNodeRecords(List<String> nodeIds);

    /**
     * 删除用例任务记录
     */
    boolean deleteTaskRecord(String recordId);

    /**
     * 批量删除用例任务记录，并级联清理关联的用例执行历史及组件执行日志
     */
    boolean deleteTaskRecords(List<String> recordIds);

    /**
     * 删除用例执行历史
     */
    boolean deleteFeatureHistory(String historyId);

    /**
     * 批量删除用例执行历史
     */
    boolean deleteFeatureHistories(List<String> historyIds);

    /**
     * 按用例ID批量删除用例执行历史及执行明细（用例删除时级联清理）
     */
    boolean deleteFeatureHistoriesByFeatureIds(List<String> featureIds);

    /**
     * 告知 master 插件可用性发生了变化（启用/删除），
     * 由 master 将“立即拉取一次插件”的指令扇出给所有在线 client。
     *
     * @return master 是否受理，不代表所有 client 已刷新完成
     */
    boolean notifyPluginChanged();

    /**
     * 重试失败的流水线执行：从失败节点开始按原流水线顺序继续执行
     *
     * @return master 是否受理本次重试
     */
    boolean retryPipelineHistory(String historyId);

    /**
     * 释放环境占用的运行态端口（环境归档或物理删除时调用）
     *
     * @param envId 环境ID
     * @return master 是否受理
     */
    boolean releaseEnvironmentPorts(String envId);

    /**
     * 同步PR节点状态并推进/终止流水线执行（PR webhook、手动刷新、关闭PR时调用）
     *
     * @param command 节点状态同步命令
     * @return master 是否受理
     */
    boolean syncPrNode(PrNodeSyncCommand command);

    /**
     * 删除指定部署记录
     *
     * @return master 是否受理
     */
    boolean deleteDeployment(String deploymentId);
}
