package com.zj.common.enums;

import lombok.Getter;

/**
 * API 维护状态
 *
 * @author guyuelan
 */
@Getter
public enum ApiStatus {
    DEVELOPING(1),
    FINISHED(2),
    DEPRECATED(3),;

    ApiStatus(Integer status) {
        this.status = status;
    }

    private final Integer status;

}
