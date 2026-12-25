package com.zj.demand.entity;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 工作台角标：待办 / 已办 / 已创建 / 全部，按工作项条数（含子节点）统计。
 *
 * @author guyuelan
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class WorkItemCountDto {

    private Integer todo;

    private Integer done;

    private Integer created;

    private Integer all;
}
