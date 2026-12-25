package com.zj.demand.entity;

import lombok.Data;

/**
 * 空间成员未完成工作项统计：移除成员前检查其作为处理人在空间下未完成的需求与缺陷数量。
 *
 * @author guyuelan
 */
@Data
public class SpaceMemberUnfinishedDto {

    /**
     * 用户ID
     */
    private String userId;

    /**
     * 未完成需求数量
     */
    private Integer demandCount;

    /**
     * 未完成缺陷数量
     */
    private Integer bugCount;
}
