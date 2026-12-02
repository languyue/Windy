package com.zj.domain.entity.enums;

import java.util.Arrays;
import java.util.Objects;

/**
 * 工作台数据范围。
 *
 * <p>前四个由现有字段即可支持；starred / recent / draft 需要额外的关注、访问、草稿存储，
 * 当前未实现，查询侧直接返回空列表。</p>
 *
 * @author guyuelan
 */
public enum WorkItemScope {
    TODO,
    DONE,
    CREATED,
    ALL,
    STARRED,
    RECENT,
    DRAFT,;

    /**
     * 按前端传值解析，缺省与非法值都回落到待办
     */
    public static WorkItemScope convert(String scope) {
        if (Objects.isNull(scope)) {
            return TODO;
        }
        return Arrays.stream(values()).filter(item -> item.name().equalsIgnoreCase(scope.trim()))
                .findFirst().orElse(TODO);
    }

    /**
     * 是否需要查询侧直接返回空：对应能力尚未建设
     */
    public boolean isEmptyScope() {
        return this == STARRED || this == RECENT || this == DRAFT;
    }
}
