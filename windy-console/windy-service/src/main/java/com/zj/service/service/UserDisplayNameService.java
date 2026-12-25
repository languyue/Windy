package com.zj.service.service;

import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.repository.auth.IUserQueryRepository;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;

/**
 * 用户展示名批量查询：执行人/处理人落库的是用户 ID，展示时昵称优先、再回退用户名。
 *
 * <p>pipeline 等域不允许直接依赖 auth 域，需要回填展示名的域统一经这里取。</p>
 */
@Service
public class UserDisplayNameService {

  private final IUserQueryRepository userRepository;

  public UserDisplayNameService(IUserQueryRepository userRepository) {
    this.userRepository = userRepository;
  }

  public Map<String, String> getDisplayNames(Collection<String> userIds) {
    if (Objects.isNull(userIds) || userIds.isEmpty()) {
      return Collections.emptyMap();
    }
    List<String> ids = userIds.stream().filter(StringUtils::isNotBlank).distinct()
        .collect(Collectors.toList());
    if (ids.isEmpty()) {
      return Collections.emptyMap();
    }
    List<UserBO> users = userRepository.getUserByUserList(ids);
    if (Objects.isNull(users)) {
      return Collections.emptyMap();
    }
    Map<String, String> displayNames = new LinkedHashMap<>();
    users.stream().filter(Objects::nonNull)
        .filter(user -> StringUtils.isNotBlank(user.getUserId()))
        .forEach(user -> displayNames.putIfAbsent(user.getUserId(), displayName(user)));
    return displayNames;
  }

  private String displayName(UserBO user) {
    if (StringUtils.isNotBlank(user.getNickName())) {
      return user.getNickName();
    }
    if (StringUtils.isNotBlank(user.getUserName())) {
      return user.getUserName();
    }
    return user.getUserId();
  }
}
