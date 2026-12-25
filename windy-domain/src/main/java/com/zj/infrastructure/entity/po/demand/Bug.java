package com.zj.infrastructure.entity.po.demand;

import lombok.Data;

@Data
public class Bug {

    private Long id;

    /**
     * bug名称
     * */
    private String bugName;

    /**
     * bug的ID
     * */
    private String bugId;

    /**
     * 父缺陷Id，NULL/空表示顶层缺陷
     * */
    private String parentId;

    /**
     * bug发生环境
     * */
    private String environment;

    /**
     * bug现象
     * */
    private String scene;

    /**
     * 重现步骤
     * */
    private String replayStep;

    /**
     * 期待结果
     * */
    private String expectResult;

    /**
     * 实际结果
     * */
    private String realResult;

    /**
     * 提出人名称
     * */
    private String proposerName;

    /**
     * 提出人
     * */
    private String proposer;

    /**
     * 工作量
     */
    private Integer workload;

    /**
     * 接受人名称
     * */
    private String acceptorName;

    /**
     *
     * 接受人*/
    private String acceptor;

    /**
     * bug处理开始时间
     * */
    private Long startTime;

    /**
     * 标签
     * */
    private String tags;

    /**
     * bug级别
     * */
    private Integer level;

    /**
     * 预计结束时间（毫秒时间戳），NULL表示未设置
     * */
    private Long expectTime;

    /**
     * bug状态
     * */
    private Integer status;

    /**
     * 空间ID
     */
    private String spaceId;

    /**
     * 关联ID(目前是需求ID、未来可能是任务或者是线上事故ID等)
     */
    private String relationId;

    /**
     * 迭代ID
     */
    private String iterationId;

    /**
     * 创建时间
     * */
    private Long createTime;

    /**
     * 更新时间
     * */
    private Long updateTime;
}
