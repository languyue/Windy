package com.zj.domain.repository.auth;

import com.zj.contract.model.rpc.PageSize;
import com.zj.domain.entity.bo.auth.AuditLogBO;
import com.zj.domain.entity.bo.auth.AuditLogQueryBO;
import java.util.List;

/**
 * 系统审计日志的读接口。
 *
 * @author guyuelan
 */
public interface IAuditLogQueryRepository {

  /**
   * 分页查询审计日志
   * @param query 查询条件
   * @param page 页码，从1开始
   * @param size 每页条数
   * @return 分页结果
   */
  PageSize<AuditLogBO> queryAuditLogs(AuditLogQueryBO query, int page, int size);

  /**
   * 导出审计日志，按创建时间倒序最多返回 maxRows 条
   * @param query 查询条件
   * @param maxRows 最大返回条数
   * @return 审计日志列表
   */
  List<AuditLogBO> exportAuditLogs(AuditLogQueryBO query, int maxRows);
}
