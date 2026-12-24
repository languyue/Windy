package com.zj.pipeline.entity.enums;

import lombok.Getter;

@Getter
public enum GitEventType {
    PUSH("push", "代码提交"),
    PULL_REQUEST("pull_request", "PR更新"),
    PULL_REQUEST_REVIEW("pull_request_review", "PR审核");

    private final String type;
    private final String desc;

    GitEventType(String type, String desc) {
        this.type = type;
        this.desc = desc;
    }
}
