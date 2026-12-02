package com.zj.demand.entity;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 工作台统一列表项，需求与缺陷共用。
 *
 * @author guyuelan
 */
@Data
public class WorkItemDto {

    /**
     * demand_id 或 bug_id
     */
    private String id;

    /**
     * story / bug
     */
    private String type;

    /**
     * 标题：demand_name / bug_name
     */
    private String title;

    /**
     * 状态值
     */
    private Integer status;

    /**
     * 状态名称，取自 business_status.status_name
     */
    private String statusName;

    /**
     * 状态颜色，取自 business_status.status_color
     */
    private String statusColor;

    /**
     * 优先级，null 表示未设置
     */
    private Integer level;

    /**
     * 迭代ID
     */
    private String iterationId;

    /**
     * 迭代名称
     */
    private String iterationName;

    /**
     * 预计结束时间（毫秒时间戳），0 表示未设置
     */
    private Long expectTime;

    /**
     * 开始时间
     */
    private Long startTime;

    /**
     * 创建时间
     */
    private Long createTime;

    /**
     * 更新时间
     */
    private Long updateTime;

    /**
     * 提出人
     */
    private String proposer;

    /**
     * 提出人名称
     */
    private String proposerName;

    /**
     * 处理人
     */
    private String acceptor;

    /**
     * 处理人名称
     */
    private String acceptorName;

    /**
     * 空间ID
     */
    private String spaceId;

    /**
     * 空间名称
     */
    private String spaceName;

    /**
     * 标签，英文逗号拼接，原样返回
     */
    private String tags;

    /**
     * 父节点ID，空字符串表示顶层
     */
    private String parentId;

    /**
     * 直接子节点数量
     */
    private Integer childCount;

    /**
     * 是否逾期：预计结束时间已过且未进入终态
     */
    private Boolean overdue;

    /**
     * 子节点，已按同一排序规则排好
     */
    private List<WorkItemDto> children = new ArrayList<>();
}
