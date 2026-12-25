package com.zj.domain.entity.enums;

/**
 * 状态变更动作来源。
 *
 * <p>人工更新与批量更新共用同一套人工迁移矩阵；系统推进（代码推送、发布完成、
 * 工作项开始后自动启动迭代）使用独立动作，只允许系统事件触发的迁移，
 * 避免人工越过状态机直接写入最终态。</p>
 *
 * @author guyuelan
 */
public enum StatusAction {
    USER_UPDATE,
    BATCH_UPDATE,
    SYSTEM_PUSH,
    SYSTEM_PUBLISH,
    AUTO_START
}
