package com.zj.domain.entity.enums;

import java.util.Arrays;
import java.util.Objects;

/**
 * 工作台工作项类型：对外的 type 取值与内部业务类型分开，避免 story/demand 命名混用。
 *
 * @author guyuelan
 */
public enum WorkItemType {
    STORY("story", BusinessStatusType.DEMAND),
    BUG("bug", BusinessStatusType.BUG);

    private final String value;

    private final BusinessStatusType statusType;

    WorkItemType(String value, BusinessStatusType statusType) {
        this.value = value;
        this.statusType = statusType;
    }

    public String getValue() {
        return value;
    }

    public BusinessStatusType getStatusType() {
        return statusType;
    }

    /**
     * 按前端传值解析，非法值返回 null 由调用侧转成参数错误
     */
    public static WorkItemType convert(String type) {
        if (Objects.isNull(type)) {
            return null;
        }
        return Arrays.stream(values()).filter(item -> item.value.equalsIgnoreCase(type.trim()))
                .findFirst().orElse(null);
    }
}
