package com.zj.demand.service;

import com.zj.contract.interaction.auth.IAuthService;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.common.id.UniqueIdService;
import com.zj.common.utils.OrikaUtil;
import com.zj.demand.entity.SpaceDto;
import com.zj.demand.entity.SpaceMemberDto;
import com.zj.demand.entity.SpaceMemberUnfinishedDto;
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
    private final SpaceAccessService spaceAccessService;

    public SpaceService(ISpaceCommandRepository spaceRepository, UniqueIdService uniqueIdService,
                        IDemandQueryRepository demandRepository, IBugQueryRepository bugRepository,
                        IterationQueryRepository iterationRepository, IMemberCommandRepository memberRepository,
                        IAuthService authService, SpaceAccessService spaceAccessService) {
        this.spaceRepository = spaceRepository;
        this.uniqueIdService = uniqueIdService;
        this.demandRepository = demandRepository;
        this.bugRepository = bugRepository;
        this.iterationRepository = iterationRepository;
        this.memberRepository = memberRepository;
        this.authService = authService;
        this.spaceAccessService = spaceAccessService;
    }

    public List<SpaceBO> getSpaceList() {
        String currentUserId = authService.getCurrentUserId();
        List<String> accessibleSpaceIds = spaceAccessService.getAccessibleSpaceIds(currentUserId);
        List<SpaceBO> spaces = spaceRepository.getSpacesByIds(accessibleSpaceIds);
        spaces.forEach(space -> space.setAdmin(spaceAccessService.isAdmin(space, currentUserId)));
        return spaces;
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
            space.setAdmin(true);
        }
        return space;
    }

    public boolean updateSpace(String spaceId, SpaceDto spaceDto) {
        SpaceBO space = spaceRepository.getSpace(spaceId);
        if (Objects.isNull(space)) {
            log.info("space not exist = {}", spaceId);
            throw new ApiException(ErrorCode.SPACE_NOT_EXIST);
        }
        spaceAccessService.assertAdmin(spaceId);
        SpaceBO spaceBO = OrikaUtil.convert(spaceDto, SpaceBO.class);
        spaceBO.setSpaceId(spaceId);
        return spaceRepository.updateSpace(spaceBO);
    }

    @Transactional
    public boolean deleteSpace(String spaceId) {
        SpaceBO space = spaceRepository.getSpace(spaceId);
        if (Objects.isNull(space)) {
            log.info("space not exist = {}", spaceId);
            throw new ApiException(ErrorCode.SPACE_NOT_EXIST);
        }
        spaceAccessService.assertAdmin(spaceId);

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
        SpaceBO space = spaceRepository.getSpace(spaceId);
        if (Objects.isNull(space)) {
            log.info("space not exist = {}", spaceId);
            throw new ApiException(ErrorCode.SPACE_NOT_EXIST);
        }
        String currentUserId = authService.getCurrentUserId();
        if (!spaceAccessService.isMember(spaceId, currentUserId)) {
            log.info("user can not access space, spaceId={}, userId={}", spaceId, currentUserId);
            throw new ApiException(ErrorCode.USER_NOT_HAVE_PERMISSION);
        }
        space.setAdmin(spaceAccessService.isAdmin(space, currentUserId));
        return space;
    }

    public List<SpaceMemberDto> querySpaceMembers(String spaceId) {
        SpaceBO space = spaceRepository.getSpace(spaceId);
        if (Objects.isNull(space)) {
            log.info("space not exist = {}", spaceId);
            throw new ApiException(ErrorCode.SPACE_NOT_EXIST);
        }
        spaceAccessService.assertMember(spaceId);
        List<UserBO> users = memberRepository.getResourceUserMembers(spaceId, MemberType.SPACE_MEMBER.getType());
        return users.stream().map(user -> {
            SpaceMemberDto memberDto = new SpaceMemberDto();
            memberDto.setSpaceId(spaceId);
            memberDto.setUserId(user.getUserId());
            memberDto.setUserName(user.getUserName());
            memberDto.setNickName(user.getNickName());
            memberDto.setAdmin(Objects.equals(user.getUserId(), space.getUserId()));
            return memberDto;
        }).collect(Collectors.toList());
    }

    public Boolean addSpaceMember(String spaceId, String userId) {
        spaceAccessService.assertAdmin(spaceId);
        ResourceMemberBO resourceMemberBO = new ResourceMemberBO();
        resourceMemberBO.setResourceId(spaceId);
        resourceMemberBO.setRelationId(userId);
        resourceMemberBO.setMemberType(MemberType.SPACE_MEMBER.getType());
        return memberRepository.addResourceMember(resourceMemberBO);
    }

    public SpaceMemberUnfinishedDto queryMemberUnfinishedWorkItems(String spaceId, String userId) {
        SpaceBO space = spaceRepository.getSpace(spaceId);
        if (Objects.isNull(space)) {
            log.info("space not exist = {}", spaceId);
            throw new ApiException(ErrorCode.SPACE_NOT_EXIST);
        }
        spaceAccessService.assertAdmin(spaceId);
        return buildMemberUnfinished(spaceId, userId);
    }

    public Boolean deleteSpaceMember(String spaceId, String userId) {
        return deleteSpaceMember(spaceId, userId, false);
    }

    public Boolean deleteSpaceMember(String spaceId, String userId, boolean force) {
        spaceAccessService.assertAdmin(spaceId);
        SpaceBO space = spaceRepository.getSpace(spaceId);
        if (Objects.nonNull(space) && Objects.equals(space.getUserId(), userId)) {
            log.info("can not remove space creator, spaceId={}, userId={}", spaceId, userId);
            throw new ApiException(ErrorCode.SPACE_CREATOR_CANNOT_REMOVE);
        }
        if (!force) {
            SpaceMemberUnfinishedDto unfinished = buildMemberUnfinished(spaceId, userId);
            if (unfinished.getDemandCount() > 0 || unfinished.getBugCount() > 0) {
                log.info("member has unfinished work items, spaceId={}, userId={}, demandCount={}, bugCount={}",
                        spaceId, userId, unfinished.getDemandCount(), unfinished.getBugCount());
                throw new ApiException(ErrorCode.SPACE_MEMBER_HAS_UNFINISHED_WORK_ITEM);
            }
        }
        return memberRepository.deleteResourceMember(spaceId, userId, MemberType.SPACE_MEMBER);
    }

    private SpaceMemberUnfinishedDto buildMemberUnfinished(String spaceId, String userId) {
        List<DemandBO> demands = demandRepository.getSpaceUserNotHandleDemands(spaceId, userId);
        List<BugBO> bugs = bugRepository.getSpaceUserNotHandleBugs(spaceId, userId);
        SpaceMemberUnfinishedDto unfinished = new SpaceMemberUnfinishedDto();
        unfinished.setUserId(userId);
        unfinished.setDemandCount(CollectionUtils.size(demands));
        unfinished.setBugCount(CollectionUtils.size(bugs));
        return unfinished;
    }
}
