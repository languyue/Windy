package com.zj.contract.rpc;

import com.zj.contract.event.TaskExecutionNotifyEvent;
import com.zj.contract.model.dispatch.DispatchTaskModel;
import com.zj.contract.model.dispatch.FeatureDispatchResult;
import com.zj.contract.model.rpc.LocalArtifactUploadResult;
import com.zj.contract.model.rpc.NodeRecordStatus;
import com.zj.contract.model.rpc.PluginCatalog;
import com.zj.contract.model.rpc.PluginInfo;
import com.zj.contract.model.rpc.ResponseStatusModel;

import java.io.File;

/**
 * client 在执行过程中回调 master 的入口。
 * 与 {@link IMasterApi} 分开声明，避免把两个方向的调用混在同一个接口里。
 *
 * <p>跨 JVM 协议：调用方是 client，实现方是 master 的 TaskResultNotifyRest 等。</p>
 */
public interface IMasterCallback {

    /**
     * 执行用例任务
     */
    FeatureDispatchResult runFeatureTask(DispatchTaskModel dispatchTaskModel);

    /**
     * 获取用例任务执行状态
     */
    ResponseStatusModel getFeatureTaskStatus(String taskRecordId);

    /**
     * 获取节点执行记录的状态，流水线节点（含审批节点）依赖该状态判断是否可以继续执行
     *
     * @param recordId 节点执行记录ID
     * @return 返回节点记录状态
     */
    NodeRecordStatus getNodeRecordStatus(String recordId);

    /**
     * 接受来自Client节点的结果通知事件
     *
     * @param resultEvent 通知的结果
     * @return 处理是否成功
     */
    boolean notifyExecuteEvent(TaskExecutionNotifyEvent resultEvent);

    /**
     * 加载可用的插件目录，client会定时轮训当前接口以此来完成每个节点的插件安装。
     * 只返回摘要，jar 字节走 {@link #getPluginContent(String)} 按需下载。
     *
     * <p>返回结果的 cleanAll 标识本次列表能否作为本地清理依据：master 读取失败时
     * 返回 cleanAll=false 的空目录，client 不得据此删除本地插件。</p>
     *
     * @return 返回插件目录，不可达时仍返回非null对象
     */
    PluginCatalog getPluginCatalog();

    /**
     * 按插件名下载插件内容，仅在本地指纹与摘要不一致时调用
     *
     * @param pluginName 插件文件名
     * @return 返回插件内容，插件不存在时返回null
     */
    PluginInfo getPluginContent(String pluginName);

    /**
     * 上传构建产物到 master 内置制品库。
     *
     * <p>未配置 maven 仓库时，client 构建完成后走该通道归档制品，
     * 返回的 repoUrl 写入执行上下文并随节点结果上报给 master 落库。</p>
     *
     * @param serviceName  服务名
     * @param fileName     制品文件名
     * @param digest       制品SHA-256摘要，格式 sha256:hex
     * @param artifactFile 制品文件
     * @return 上传结果，master 不可达或上传失败时返回 null
     */
    LocalArtifactUploadResult uploadLocalArtifact(String serviceName, String fileName, String digest,
        File artifactFile);
}
