package com.zj.demand.service;

import com.zj.common.adapter.auth.IAuthService;
import com.zj.common.exception.ApiException;
import com.zj.contract.exception.ErrorCode;
import com.zj.common.adapter.uuid.UniqueIdService;
import com.zj.common.utils.OrikaUtil;
import com.zj.demand.entity.SpaceDto;
import com.zj.demand.entity.SpaceMemberDto;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.entity.bo.demand.BugBO;
import com.zj.domain.entity.bo.demand.DemandBO;
import com.zj.domain.entity.bo.demand.IterationBO;
import com.zj.domain.entity.bo.demand.SpaceBO;
import com.zj.domain.entity.bo.service.ResourceMemberBO;
import com.zj.domain.entity.enums.MemberType;
import com.zj.domain.repository.demand.IBugQueryRepository;
import com.zj.domain.repository.demand.IDemandQueryRepository;
import com.zj.domain.repository.demand.IMemberCommandRepository;
import com.zj.domain.repository.demand.ISpaceCommandRepository;
import com.zj.domain.repository.demand.IterationQueryRepository;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

@Slf4j
@Service
public class SpaceService {

    private final ISpaceCommandRepository spaceRepository;
    private final UniqueIdService uniqueIdService;
    private final IDemandQueryRepository demandRepository;
    private final IBugQueryRepository bugRepository;
    private final IterationQueryRepository iterationRepository;
    private final IMemberCommandRepository memberRepository;
    private final IAuthService authService;

    public SpaceService(ISpaceCommandRepository spaceRepository, UniqueIdService uniqueIdService,
                        IDemandQueryRepository demandRepository, IBugQueryRepository bugRepository,
                        IterationQueryRepository iterationRepository, IMemberCommandRepository memberRepository,
                        IAuthService authService) {
        this.spaceRepository = spaceRepository;
        this.uniqueIdService = uniqueIdService;
        this.demandRepository = demandRepository;
        this.bugRepository = bugRepository;
        this.iterationRepository = iterationRepository;
        this.memberRepository = memberRepository;
        this.authService = authService;
    }

    public List<SpaceBO> getSpaceList() {
        return spaceRepository.getSpaceList();
    }

    @Transactional
    public SpaceBO createSpace(SpaceDto spaceDto) {
        SpaceBO spaceBO = OrikaUtil.convert(spaceDto, SpaceBO.class);
        String currentUserId = authService.getCurrentUserId();
        spaceBO.setUserId(currentUserId);
        spaceBO.setSpaceId(uniqueIdService.getUniqueId());
        SpaceBO space = spaceRepository.createSpace(spaceBO);
        if (Objects.nonNull(space)) {
            Boolean addResult = addSpaceMember(space.getSpaceId(), currentUserId);
            log.info("add default space member result={}", addResult);
        }
        return space;
    }

    public boolean updateSpace(String spaceId, SpaceDto spaceDto) {
        SpaceBO space = spaceRepository.getSpace(spaceId);
        if (Objects.isNull(space)) {
            log.info("space not exist = {}", spaceId);
            throw new ApiException(ErrorCode.SPACE_NOT_EXIST);
        }
        SpaceBO spaceBO = OrikaUtil.convert(spaceDto, SpaceBO.class);
        spaceBO.setSpaceId(spaceId);
        return spaceRepository.updateSpace(spaceBO);
    }

    @Transactional
    public boolean deleteSpace(String spaceId) {
        List<IterationBO> spaceIterationList = iterationRepository.getSpaceNotHandleIterations(spaceId);
        if (CollectionUtils.isNotEmpty(spaceIterationList)) {
            log.info("space has iterations can not delete spaceId={}", spaceId);
            throw new ApiException(ErrorCode.SPACE_HAS_NOT_COMPLETE_ITERATION);
        }

        List<DemandBO> notHandleDemands = demandRepository.getSpaceNotHandleDemands(spaceId);
        if (CollectionUtils.isNotEmpty(notHandleDemands)) {
            log.info("space has demands can not delete spaceId={}", spaceId);
            throw new ApiException(ErrorCode.SPACE_HAS_NOT_COMPLETE_DEMAND);
        }

        List<BugBO> notHandleBugs = bugRepository.getSpaceNotHandleBugs(spaceId);
        if (CollectionUtils.isNotEmpty(notHandleBugs)) {
            log.info("space has bugs can not delete spaceId={}", spaceId);
            throw new ApiException(ErrorCode.SPACE_HAS_NOT_COMPLETE_BUG);
        }
        boolean deleteMembers = memberRepository.deleteResourceMemberByType(spaceId, MemberType.SPACE_MEMBER);
        log.info("delete space members result={}", deleteMembers);
        return spaceRepository.deleteSpace(spaceId);
    }

    public SpaceBO getSpace(String spaceId) {
        return spaceRepository.getSpace(spaceId);
    }

    public List<SpaceMemberDto> querySpaceMembers(String spaceId) {
        List<UserBO> users = memberRepository.getResourceUserMembers(spaceId, MemberType.SPACE_MEMBER.getType());
        return users.stream().map(user -> {
            SpaceMemberDto memberDto = new SpaceMemberDto();
            memberDto.setSpaceId(spaceId);
            memberDto.setUserId(user.getUserId());
            memberDto.setUserName(user.getUserName());
            memberDto.setNickName(user.getNickName());
            return memberDto;
        }).collect(Collectors.toList());
    }

    public Boolean addSpaceMember(String spaceId, String userId) {
        ResourceMemberBO resourceMemberBO = new ResourceMemberBO();
        resourceMemberBO.setResourceId(spaceId);
        resourceMemberBO.setRelationId(userId);
        resourceMemberBO.setMemberType(MemberType.SPACE_MEMBER.getType());
        return memberRepository.addResourceMember(resourceMemberBO);
    }

    public Boolean deleteSpaceMember(String spaceId, String userId) {
        return memberRepository.deleteResourceMember(spaceId, userId, MemberType.SPACE_MEMBER);
    }
}
