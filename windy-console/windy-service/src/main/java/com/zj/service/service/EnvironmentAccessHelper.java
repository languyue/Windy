package com.zj.service.service;

import com.zj.contract.interaction.auth.IAuthService;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.ResourceBO;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.repository.auth.IResourceQueryRepository;
import com.zj.domain.repository.auth.IUserQueryRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

/**
 * 环境管理访问控制辅助：当前登录用户、平台管理员判断与用户名称批量加载。
 *
 * <p>windy-service 不依赖 windy-auth，因此管理员判定直接复用 auth 域的查询仓储：
 * 用户自身资源与所在组织资源中任意一条命中 {@code system:write} + {@code *} 即视为平台管理员。</p>
 */
@Component
public class EnvironmentAccessHelper {

  private static final String ANY_OPERATE = "*";

  private static final String SYSTEM_WRITE = "system:write";

  private final IAuthService authService;

  private final IUserQueryRepository userRepository;

  private final IResourceQueryRepository resourceRepository;

  public EnvironmentAccessHelper(IAuthService authService, IUserQueryRepository userRepository,
      IResourceQueryRepository resourceRepository) {
    this.authService = authService;
    this.userRepository = userRepository;
    this.resourceRepository = resourceRepository;
  }

  public String requireCurrentUserId() {
    String userId = authService.getCurrentUserId();
    if (StringUtils.isBlank(userId)) {
      throw new ApiException(ErrorCode.USER_TOKEN_INVALID);
    }
    return userId;
  }

  public boolean isAdmin(String userId) {
    if (StringUtils.isBlank(userId)) {
      return false;
    }
    List<ResourceBO> resources = new ArrayList<>();
    resources.addAll(safeList(resourceRepository.getResourceByUserId(userId)));
    UserBO user = userRepository.getUserByUserId(userId);
    if (Objects.nonNull(user) && StringUtils.isNotBlank(user.getGroupId())) {
      resources.addAll(safeList(resourceRepository.getResourceByUserId(user.getGroupId())));
    }
    return resources.stream().anyMatch(resource -> Objects.nonNull(resource)
        && SYSTEM_WRITE.equals(resource.getContent())
        && ANY_OPERATE.equals(resource.getOperate()));
  }

  /**
   * 批量加载用户信息，返回 userId -> UserBO
   */
  public Map<String, UserBO> getUserMap(Collection<String> userIds) {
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
    Map<String, UserBO> userMap = new LinkedHashMap<>();
    users.stream().filter(Objects::nonNull)
        .filter(user -> StringUtils.isNotBlank(user.getUserId()))
        .forEach(user -> userMap.putIfAbsent(user.getUserId(), user));
    return userMap;
  }

  public String displayName(Map<String, UserBO> userMap, String userId) {
    if (StringUtils.isBlank(userId)) {
      return null;
    }
    UserBO user = userMap.get(userId);
    if (Objects.isNull(user)) {
      return userId;
    }
    if (StringUtils.isNotBlank(user.getNickName())) {
      return user.getNickName();
    }
    if (StringUtils.isNotBlank(user.getUserName())) {
      return user.getUserName();
    }
    return userId;
  }

  public String userDisplayName(String userId) {
    if (StringUtils.isBlank(userId)) {
      return null;
    }
    return displayName(getUserMap(Collections.singletonList(userId)), userId);
  }

  private List<ResourceBO> safeList(List<ResourceBO> source) {
    return Objects.isNull(source) ? Collections.emptyList() : source;
  }
}
