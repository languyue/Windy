package com.zj.domain.entity.bo.demand;

import com.zj.domain.entity.vo.BaseQuery;
import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class BugQueryBO extends BaseQuery {

    /**
     * 分页号
     */
    private Integer page;

    /**
     * 分页大小
     */
    private Integer size;

    /**
     * 缺陷名称
     */
    private String name;

    /**
     * 缺陷状态
     */
    private Integer status;

    /**
     * 空间ID
     */
    private String spaceId;

    /**
     * 可访问空间ID范围：null 表示不限制，空集合表示无可见数据
     */
    private List<String> spaceIds;

    /**
     * 迭代ID
     */
    private String iterationId;

    /**
     * 处理人
     */
    private String acceptor;

    /**
     * 用户ID
     */
    private String proposer;
}
