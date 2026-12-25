package com.zj.demand.entity;

import lombok.Data;

/**
 * 工作台列表 / 分组计数的查询参数，列表与分组共用同一套筛选条件。
 *
 * @author guyuelan
 */
@Data
public class WorkItemQueryDto {

    /**
     * 工作项类型：story / bug
     */
    private String type;

    /**
     * 数据范围：todo（默认）/ done / created / all / starred / recent / draft
     */
    private String scope;

    /**
     * 标题模糊匹配
     */
    private String name;

    /**
     * 状态精确匹配
     */
    private Integer status;

    /**
     * 优先级
     */
    private Integer level;

    /**
     * 创建时间区间起点（含）
     */
    private Long createTimeStart;

    /**
     * 创建时间区间终点（含）
     */
    private Long createTimeEnd;

    /**
     * 预计结束区间起点（含）
     */
    private Long expectTimeStart;

    /**
     * 预计结束区间终点（含）
     */
    private Long expectTimeEnd;

    /**
     * 处理人用户ID
     */
    private String acceptor;

    /**
     * 空间ID
     */
    private String spaceId;

    /**
     * 预留参数：工作台当前不暴露迭代维度，接收后忽略
     */
    private String iterationId;

    /**
     * 分组维度：space（默认）/ level，仅 group-counts 使用
     */
    private String groupBy;

    /**
     * 页码，从 1 开始
     */
    private Integer page = 1;

    /**
     * 每页根节点数量
     */
    private Integer size = 10;

    /**
     * 排序字段：expectTime（默认）/ createTime / updateTime / level
     */
    private String sortBy = "expectTime";

    /**
     * 排序方向：asc（默认）/ desc
     */
    private String sortOrder = "asc";
}
