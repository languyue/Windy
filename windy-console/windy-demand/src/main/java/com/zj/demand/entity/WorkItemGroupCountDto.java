package com.zj.demand.entity;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 工作台分组计数：key 用于匹配，label 直接展示。
 *
 * @author guyuelan
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class WorkItemGroupCountDto {

    private String key;

    private String label;

    private Integer count;
}
