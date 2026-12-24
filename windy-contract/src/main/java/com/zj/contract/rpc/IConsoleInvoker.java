package com.zj.contract.rpc;

import com.zj.contract.event.EnvironmentDeployEvent;
import com.zj.contract.event.PipelineFinishedEvent;
import com.zj.contract.model.pr.PrNodeRequest;
import com.zj.contract.model.pr.PrNodeSyncResult;

/**
 * master 向 console 投递的事件通道。
 *
 * 运行态进程不再直接写配置域与业务域的表，跨域影响一律通过这里通知归属进程自己处理。
 *
 * <p>跨 JVM 协议：调用方是 master，实现方是 console 的 PipelineFinishedRest。</p>
 *
 * @author guyuelan
 */
public interface IConsoleInvoker {

    /**
     * 宣告一条流水线执行结束，由 console 决定业务域的后续状态变化
     *
     * @param event 结束事件
     * @return 投递是否成功
     */
    boolean notifyPipelineFinished(PipelineFinishedEvent event);

    /**
     * 通知 console 部署节点已结束，由 console 更新环境已部署应用与兜底视图
     *
     * @param event 环境部署事件
     * @return 投递是否成功
     */
    boolean notifyEnvironmentDeploy(EnvironmentDeployEvent event);

    /**
     * PR审核节点执行：主动查询Git平台PR与CR状态并返回节点同步结果
     *
     * @param request PR节点请求
     * @return 同步结果，console 不可达时返回 null
     */
    PrNodeSyncResult syncPrReview(PrNodeRequest request);

    /**
     * PR合并节点执行：再次校验PR与CR后在Git平台合并，并按创建时选项建tag/删分支
     *
     * @param request PR节点请求
     * @return 合并结果，console 不可达时返回 null
     */
    PrNodeSyncResult mergePr(PrNodeRequest request);
}
