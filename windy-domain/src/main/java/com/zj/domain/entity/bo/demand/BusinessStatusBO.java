package com.zj.domain.entity.bo.demand;

import lombok.Data;

import java.util.Objects;

@Data
public class BusinessStatusBO {

    /**
     * 业务操作类型：不可变更（终态）起始值。
     *
     * <p>字典约定 1 为可变更状态，2 为不可变更状态；种子数据中另有 3（需求已拒绝、迭代已关闭），
     * 同属终态，因此统一按 operateType >= 2 判定。</p>
     */
    public static final int UNCHANGEABLE_OPERATE_TYPE = 2;

    private Long id;

    /**
     * 业务名称
     */
    private String statusName;

    /**
     * 业务类型
     */
    private String type;

    /**
     * 业务类型值
     */
    private Integer value;

    /**
     * 排序
     */
    private Integer sort;

    /**
     * 业务操作类型： 1 可变更 2 业务当前状态类型不允许变更
     */
    private Integer operateType;

    /**
     * 业务状态颜色值
     */
    private String statusColor;

    public boolean isUnchangeable() {
        return Objects.nonNull(operateType) && operateType >= UNCHANGEABLE_OPERATE_TYPE;
    }
}
