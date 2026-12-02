package com.zj.demand.entity;

import lombok.Data;

import java.util.List;

/**
 * 批量修改工作项状态。
 *
 * @author guyuelan
 */
@Data
public class BatchWorkItemStatusDto {

    /**
     * 工作项类型：story / bug
     */
    private String type;

    /**
     * 工作项ID列表
     */
    private List<String> ids;

    /**
     * 目标状态值，必须在对应业务类型的字典中存在
     */
    private Integer status;
}
