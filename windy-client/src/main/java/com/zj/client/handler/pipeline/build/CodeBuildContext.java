package com.zj.client.handler.pipeline.build;

import com.zj.client.service.BuildProcessRegistry;
import lombok.Data;

@Data
public class CodeBuildContext {
    /**
     * 服务名称
     */
    private String serviceName;

    /**
     * 构建的文件
     */
    private String buildFile;

    /**
     * 服务的目录
     */
    private String targetDir;

    /**
     * 构建工具的安装目录
     */
    private String buildPath;

    /**
     * 构建的版本
     */
    private String version;

    /**
     * 构建失败时的错误摘要
     */
    private String lastError;

    /**
     * 构建超时时间（毫秒），由流水线节点超时时间换算
     */
    private long timeoutMillis;

    /**
     * 构建是否因为超时被终止
     */
    private boolean timedOut;

    /**
     * 当前构建的进程取消令牌，用于停止流水线/节点超时时杀进程
     */
    private BuildProcessRegistry.BuildProcess cancellation;
}
