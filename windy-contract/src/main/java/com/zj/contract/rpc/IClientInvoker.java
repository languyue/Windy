package com.zj.contract.rpc;

import com.zj.contract.model.dispatch.StopDispatch;
import com.zj.contract.model.feature.exec.FeatureExecuteParam;
import com.zj.contract.model.feature.exec.GenerateParam;
import com.zj.contract.model.pipeline.node.TaskNode;
import com.zj.contract.model.rpc.ClientCollectDto;
import com.zj.contract.model.service.ToolLoadResult;
import com.zj.contract.model.service.ToolVersionDto;

import java.util.List;

/**
 * master 向 client 下发任务的入口。
 *
 * <p>跨 JVM 协议：调用方是 master，实现方是 client 的 TaskDispatchRest。</p>
 */
public interface IClientInvoker {

    /**
     * 触发执行API二方包执行
     * @param generateParam 生产信息
     * @return 是否触发成功
     */
    boolean runGenerateTask(GenerateParam generateParam);

    /**
     * 执行流水线任务
     * @param pipelineTask 流水线任务信息
     * @param isRequestSingle 是否继续固定单节点执行
     * @param singleIp client节点IP
     * @return 触发流水线是否成功
     */
    boolean runPipelineTask(TaskNode pipelineTask, boolean isRequestSingle, String singleIp);

    /**
     * 将流水线任务直发到指定的 client 实例（host:port），用于精确控制落点、避免负载均衡选中失联节点
     * @param pipelineTask 流水线任务信息
     * @param clientAddress client 实例注册地址（host:port）
     * @return 是否触发成功
     */
    default boolean runPipelineTaskToInstance(TaskNode pipelineTask, String clientAddress) {
        return false;
    }

    /**
     * 探测指定 client 实例是否可达（短超时），用于失联判定前的可达性复核
     * @param clientAddress client 实例地址（host:port）
     * @return 是否可达
     */
    default boolean pingClient(String clientAddress) {
        return false;
    }

    /**
     * 执行用例任务
     * @param featureParam 用例任务信息
     * @return 用例是否触发成功
     */
    boolean runFeatureTask(FeatureExecuteParam featureParam);

    /**
     * 停止任务状态轮训
     * @param stopDispatch 停止的任务信息
     */
    void stopTaskLoopQuery(StopDispatch stopDispatch);

    /**
     * 获取client节点监控
     * @return client节点监控信息
     */
    List<ClientCollectDto> requestClientMonitor();

    /**
     * 校验配置的工具是否在所有client节点安装，在Windy的全局配置中使用
     * @param toolVersion 工具版本信息
     * @return 返回工具测试安装结果
     */
    List<ToolLoadResult> loadBuildTool(ToolVersionDto toolVersion);

    /**
     * 通知所有在线client立即拉取一次插件，用于插件变更后的实时生效。
     * 推送只是加速手段，client的定时轮询仍然是最终一致性的保障。
     */
    void refreshPlugins();
}
