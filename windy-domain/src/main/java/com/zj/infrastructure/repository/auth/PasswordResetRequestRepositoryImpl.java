package com.zj.infrastructure.repository.auth;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.auth.PasswordResetRequestBO;
import com.zj.domain.repository.auth.IPasswordResetRequestRepository;
import com.zj.infrastructure.entity.po.auth.PasswordResetRequest;
import com.zj.infrastructure.mapper.auth.PasswordResetRequestMapper;
import java.util.Collections;
import java.util.List;
import org.springframework.stereotype.Repository;

/**
 * 忘记密码找回申请仓储实现。
 *
 * @author guyuelan
 */
@Repository
public class PasswordResetRequestRepositoryImpl
    extends ServiceImpl<PasswordResetRequestMapper, PasswordResetRequest>
    implements IPasswordResetRequestRepository {

  @Override
  public Boolean createRequest(PasswordResetRequestBO request) {
    PasswordResetRequest po = OrikaUtil.convert(request, PasswordResetRequest.class);
    return save(po);
  }

  @Override
  public void updateRequestStatus(String requestId, Integer status, String handleBy,
      String handleByName, String remark, long updateTime) {
    update(new LambdaUpdateWrapper<PasswordResetRequest>()
        .eq(PasswordResetRequest::getRequestId, requestId)
        .set(PasswordResetRequest::getStatus, status)
        .set(PasswordResetRequest::getHandleBy, handleBy)
        .set(PasswordResetRequest::getHandleByName, handleByName)
        .set(PasswordResetRequest::getRemark, remark)
        .set(PasswordResetRequest::getUpdateTime, updateTime));
  }

  @Override
  public PasswordResetRequestBO getByRequestId(String requestId) {
    PasswordResetRequest request = getOne(Wrappers.lambdaQuery(PasswordResetRequest.class)
        .eq(PasswordResetRequest::getRequestId, requestId));
    return OrikaUtil.convert(request, PasswordResetRequestBO.class);
  }

  @Override
  public List<PasswordResetRequestBO> queryRequests(Integer status) {
    LambdaQueryWrapper<PasswordResetRequest> wrapper =
        Wrappers.lambdaQuery(PasswordResetRequest.class);
    if (status != null) {
      wrapper.eq(PasswordResetRequest::getStatus, status);
    }
    wrapper.orderByDesc(PasswordResetRequest::getCreateTime);
    List<PasswordResetRequest> list = list(wrapper);
    if (list == null || list.isEmpty()) {
      return Collections.emptyList();
    }
    return OrikaUtil.convertList(list, PasswordResetRequestBO.class);
  }

  @Override
  public PasswordResetRequestBO findPendingByUserId(String userId) {
    PasswordResetRequest request = getOne(Wrappers.lambdaQuery(PasswordResetRequest.class)
        .eq(PasswordResetRequest::getUserId, userId)
        .eq(PasswordResetRequest::getStatus, 0)
        .orderByDesc(PasswordResetRequest::getCreateTime)
        .last("LIMIT 1"));
    return OrikaUtil.convert(request, PasswordResetRequestBO.class);
  }
}
