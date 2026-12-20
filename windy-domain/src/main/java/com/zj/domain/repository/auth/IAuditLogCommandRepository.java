package com.zj.domain.repository.auth;

import com.zj.domain.entity.bo.auth.AuditLogBO;
import com.zj.domain.repository.marker.ConfigCommandRepository;

/**
 * 系统审计日志的写接口，写 owner 为 windy-console。
 *
 * @author guyuelan
 */
public interface IAuditLogCommandRepository extends IAuditLogQueryRepository,
    ConfigCommandRepository {

  /**
   * 写入一条审计日志
   * @param auditLogBO 审计日志
   * @return 是否成功
   */
  Boolean createAuditLog(AuditLogBO auditLogBO);

  /**
   * 删除指定时间之前的审计日志，用于留存期清理
   * @param createTimeBefore 截止时间戳（毫秒），小于该时间的记录被删除
   * @return 删除条数
   */
  Integer deleteAuditLogsBefore(long createTimeBefore);
}
