package com.zj.domain.entity.bo.demand;

import com.zj.domain.entity.vo.BaseQuery;
import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class DemandQueryBO extends BaseQuery {
  /**
   * 需求状态
   */
  private Integer status;

  /**
   * 分页数
   */
  private Integer page;

  /**
   * 页大小
   */
  private Integer pageSize;

  /**
   * 需求名称
   */
  private String name;

  /**
   * 用户ID
   */
  private String proposer;

  /**
   * 迭代ID
   */
  private String iterationId;

  /**
   * 空间ID
   */
  private String spaceId;

  /**
   * 可访问空间ID范围：null 表示不限制，空集合表示无可见数据
   */
  private List<String> spaceIds;

  /**
   * 处理人Id
   */
  private String acceptor;
}
