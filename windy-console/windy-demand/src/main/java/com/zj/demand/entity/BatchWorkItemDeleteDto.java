package com.zj.demand.entity;

import lombok.Data;

import java.util.List;

/**
 * 批量删除工作项。
 *
 * @author guyuelan
 */
@Data
public class BatchWorkItemDeleteDto {

    /**
     * 工作项类型：story / bug
     */
    private String type;

    /**
     * 工作项ID列表
     */
    private List<String> ids;
}
