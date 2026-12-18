package com.zj.auth.digest;

import com.zj.auth.entity.UserSession;
import com.zj.common.digest.DigestActorProvider;
import com.zj.common.digest.DigestContext;
import org.apache.commons.lang.StringUtils;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * 从 Spring Security 上下文解析当前操作人填充摘要日志 actor。
 *
 * @author guyuelan
 */
@Component
public class SecurityDigestActorProvider implements DigestActorProvider {

  @Override
  public void fill(DigestContext context) {
    if (context == null) {
      return;
    }
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication == null || !(authentication.getPrincipal() instanceof UserSession)) {
      return;
    }
    UserSession userSession = (UserSession) authentication.getPrincipal();
    String actorName = userSession.getUsername();
    if (userSession.getUserBO() != null
        && StringUtils.isNotBlank(userSession.getUserBO().getNickName())) {
      actorName = userSession.getUserBO().getNickName();
    }
    context.actor(userSession.getUserId(), actorName);
  }
}
