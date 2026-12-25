package com.zj.demand.service;

import com.zj.contract.interaction.auth.IAuthService;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.demand.SpaceBO;
import com.zj.domain.entity.bo.service.ResourceMemberBO;
import com.zj.domain.entity.enums.MemberType;
import com.zj.domain.repository.demand.IMemberCommandRepository;
import com.zj.domain.repository.demand.ISpaceQueryRepository;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 空间访问控制：空间管理员固定为空间创建者（space.userId），成员由 resource_member（member_type=space）维护。
 *
 * @author guyuelan
 */
@Service
public class SpaceAccessService {

    private final ISpaceQueryRepository spaceRepository;
    private final IMemberCommandRepository memberRepository;
    private final IAuthService authService;

    public SpaceAccessService(ISpaceQueryRepository spaceRepository, IMemberCommandRepository memberRepository,
                              IAuthService authService) {
        this.spaceRepository = spaceRepository;
        this.memberRepository = memberRepository;
        this.authService = authService;
    }

    /**
     * 当前用户可访问的空间ID：空间成员记录并集创建者身份
     */
    public List<String> getAccessibleSpaceIds(String userId) {
        if (StringUtils.isBlank(userId)) {
            return new ArrayList<>();
        }
        Set<String> spaceIds = new LinkedHashSet<>();
        List<ResourceMemberBO> members = memberRepository.getByRelationMember(userId, MemberType.SPACE_MEMBER.getType());
        if (CollectionUtils.isNotEmpty(members)) {
            members.stream().map(ResourceMemberBO::getResourceId)
                    .filter(StringUtils::isNotBlank).forEach(spaceIds::add);
        }
        spaceRepository.getSpacesByUserId(userId).stream().map(SpaceBO::getSpaceId)
                .filter(StringUtils::isNotBlank).forEach(spaceIds::add);
        return new ArrayList<>(spaceIds);
    }

    public boolean isMember(String spaceId, String userId) {
        if (StringUtils.isBlank(spaceId) || StringUtils.isBlank(userId)) {
            return false;
        }
        SpaceBO space = spaceRepository.getSpace(spaceId);
        if (Objects.isNull(space)) {
            return false;
        }
        if (Objects.equals(space.getUserId(), userId)) {
            return true;
        }
        List<ResourceMemberBO> members = memberRepository.getByRelationMember(userId, MemberType.SPACE_MEMBER.getType());
        return CollectionUtils.isNotEmpty(members) && members.stream()
                .anyMatch(member -> spaceId.equals(member.getResourceId()));
    }

    public boolean isAdmin(String spaceId, String userId) {
        if (StringUtils.isBlank(spaceId) || StringUtils.isBlank(userId)) {
            return false;
        }
        SpaceBO space = spaceRepository.getSpace(spaceId);
        return Objects.nonNull(space) && Objects.equals(space.getUserId(), userId);
    }

    public boolean isAdmin(SpaceBO space, String userId) {
        return Objects.nonNull(space) && StringUtils.isNotBlank(userId)
                && Objects.equals(space.getUserId(), userId);
    }

    public void assertMember(String spaceId) {
        assertMember(spaceId, authService.getCurrentUserId());
    }

    public void assertMember(String spaceId, String userId) {
        if (!isMember(spaceId, userId)) {
            throw new ApiException(ErrorCode.USER_NOT_HAVE_PERMISSION);
        }
    }

    /**
     * 需求/缺陷负责人必须是空间成员；空负责人由入参校验兜底，此处直接放行
     */
    public void assertAcceptorMember(String spaceId, String acceptor) {
        if (StringUtils.isNotBlank(acceptor) && !isMember(spaceId, acceptor)) {
            throw new ApiException(ErrorCode.SPACE_ACCEPTOR_NOT_MEMBER);
        }
    }

    public void assertAdmin(String spaceId) {
        assertAdmin(spaceId, authService.getCurrentUserId());
    }

    public void assertAdmin(String spaceId, String userId) {
        if (!isAdmin(spaceId, userId)) {
            throw new ApiException(ErrorCode.USER_NOT_HAVE_PERMISSION);
        }
    }
}
