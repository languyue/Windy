package com.zj.domain.repository.auth;

import com.zj.domain.entity.bo.auth.PasswordResetRequestBO;
import com.zj.domain.repository.marker.ConfigCommandRepository;
import java.util.List;

/**
 * 忘记密码找回申请仓储。
 *
 * @author guyuelan
 */
public interface IPasswordResetRequestRepository extends ConfigCommandRepository {

  Boolean createRequest(PasswordResetRequestBO request);

  void updateRequestStatus(String requestId, Integer status, String handleBy, String handleByName,
      String remark, long updateTime);

  PasswordResetRequestBO getByRequestId(String requestId);

  List<PasswordResetRequestBO> queryRequests(Integer status);

  PasswordResetRequestBO findPendingByUserId(String userId);
}
