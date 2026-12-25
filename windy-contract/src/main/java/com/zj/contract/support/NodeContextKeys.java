package com.zj.contract.support;

/**
 * 节点运行上下文（node_record.context）中的约定键。
 *
 * <p>续查上下文：client 在节点触发成功后回传，master 落库到 node_record.context，
 * client 失联后 master 据此重建 TaskNode 只恢复状态轮询，不重复执行触发动作。</p>
 */
public final class NodeContextKeys {

    private NodeContextKeys() {
    }

    /**
     * 续查上下文在节点上下文中的键
     */
    public static final String RESUME_CONTEXT = "__resumeContext";

    /**
     * 续查类型
     */
    public static final String TYPE = "type";

    /**
     * HTTP 节点状态查询所需的触发上下文
     */
    public static final String TRIGGER_CONTEXT = "triggerContext";

    /**
     * TEST 节点状态查询所需的执行记录Id
     */
    public static final String REFRESH_RECORD_ID = "refreshRecordId";

    public static final String TYPE_HTTP = "HTTP";
    public static final String TYPE_TEST = "TEST";
}
