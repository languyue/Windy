package com.zj.domain.entity.bo.demand;

import com.zj.domain.entity.enums.WorkItemScope;
import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * 工作台统一列表的查询条件。
 *
 * <p>不分页：工作台需要按层级建树、空值排序以及跨页计数，取数交给仓储，
 * 排序与分页由业务层在内存完成。</p>
 *
 * @author guyuelan
 */
@Data
@Builder
public class WorkItemQueryBO {

    /**
     * 空间ID
     */
    private String spaceId;

    /**
     * 可访问空间ID范围：null 表示不限制，空集合表示无可见数据
     */
    private List<String> spaceIds;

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
     * 预计结束区间起点（含），传区间时排除未设置(0/NULL)的工作项
     */
    private Long expectTimeStart;

    /**
     * 预计结束区间终点（含）
     */
    private Long expectTimeEnd;

    /**
     * 处理人
     */
    private String acceptor;

    /**
     * 当前登录用户，scope=todo/done/created 的用户维度由它决定
     */
    private String currentUserId;

    /**
     * 数据范围
     */
    private WorkItemScope scope;
}
