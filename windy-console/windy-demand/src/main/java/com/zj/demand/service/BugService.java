package com.zj.demand.service;

import com.zj.contract.interaction.auth.IAuthService;
import com.zj.contract.interaction.auth.UserDetail;
import com.zj.common.id.UniqueIdService;
import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.interaction.codechange.CodeChangeView;
import com.zj.contract.interaction.codechange.ICodeChangeReader;
import com.zj.common.utils.OrikaUtil;
import com.zj.demand.entity.BugDetailDto;
import com.zj.demand.entity.BugDto;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.entity.bo.demand.BugBO;
import com.zj.domain.entity.bo.demand.BugQueryBO;
import com.zj.domain.entity.bo.demand.BusinessStatusBO;
import com.zj.domain.entity.enums.BusinessStatusType;
import com.zj.domain.entity.enums.RelationType;
import com.zj.domain.entity.enums.StatusAction;
import com.zj.domain.entity.enums.WorkItemType;
import com.zj.domain.repository.auth.IUserQueryRepository;
import com.zj.domain.repository.demand.IBugCommandRepository;
import com.zj.domain.repository.demand.IBusinessStatusQueryRepository;
import com.zj.domain.service.demand.BusinessStatusDomainService;
import com.zj.domain.service.demand.StatusTransitionDomainService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Slf4j
@Service
public class BugService {

    private final IBugCommandRepository bugRepository;
    private final UniqueIdService uniqueIdService;
    private final IAuthService authService;
    private final IUserQueryRepository userRepository;
    private final ICodeChangeReader codeChangeReader;
    private final IBusinessStatusQueryRepository businessStatusRepository;
    private final IterationService iterationService;
    private final BusinessStatusDomainService businessStatusDomainService;
    private final StatusTransitionDomainService statusTransitionDomainService;
    private final SpaceAccessService spaceAccessService;

    public BugService(IBugCommandRepository bugRepository, UniqueIdService uniqueIdService, IAuthService authService,
                      IUserQueryRepository userRepository, ICodeChangeReader codeChangeReader,
                      IBusinessStatusQueryRepository businessStatusRepository, IterationService iterationService,
                      BusinessStatusDomainService businessStatusDomainService,
                      StatusTransitionDomainService statusTransitionDomainService,
                      SpaceAccessService spaceAccessService) {
        this.bugRepository = bugRepository;
        this.uniqueIdService = uniqueIdService;
        this.authService = authService;
        this.userRepository = userRepository;
        this.codeChangeReader = codeChangeReader;
        this.businessStatusRepository = businessStatusRepository;
        this.iterationService = iterationService;
        this.businessStatusDomainService = businessStatusDomainService;
        this.statusTransitionDomainService = statusTransitionDomainService;
        this.spaceAccessService = spaceAccessService;
    }

    public BugDto createBug(BugDto bugDto) {
        if (StringUtils.isBlank(bugDto.getSpaceId())) {
            log.info("create bug spaceId is blank");
            throw new ApiException(ErrorCode.PARAM_VALIDATE_ERROR);
        }
        spaceAccessService.assertMember(bugDto.getSpaceId());
        spaceAccessService.assertAcceptorMember(bugDto.getSpaceId(), bugDto.getAcceptor());
        iterationService.checkIterationUnchangeable(bugDto.getIterationId());
        bugDto.setBugId(uniqueIdService.getUniqueId());
        BugBO bugBO = OrikaUtil.convert(bugDto, BugBO.class);
        UserDetail userDetail = authService.getUserDetail();
        bugBO.setProposer(userDetail.getUserId());
        bugBO.setProposerName(StringUtils.defaultIfBlank(userDetail.getNickName(), userDetail.getUserName()));
        return bugRepository.createBug(bugBO) ? bugDto : null;
    }

    @Transactional
    public Boolean updateBug(BugDto bugDto) {
        BugBO bug = OrikaUtil.convert(bugDto, BugBO.class);
        BugBO current = bugRepository.getBug(bug.getBugId());
        if (Objects.isNull(current)) {
            log.info("bug not exist when update bugId={}", bug.getBugId());
            throw new ApiException(ErrorCode.BUG_NOT_EXIST);
        }
        spaceAccessService.assertMember(current.getSpaceId());
        String targetSpaceId = current.getSpaceId();
        if (StringUtils.isNotBlank(bug.getSpaceId()) && !Objects.equals(bug.getSpaceId(), current.getSpaceId())) {
            spaceAccessService.assertMember(bug.getSpaceId());
            targetSpaceId = bug.getSpaceId();
        }
        // 只校验本次变更的负责人；历史数据负责人已不在空间内时允许修改其他字段
        boolean acceptorChanged = StringUtils.isNotBlank(bug.getAcceptor())
                && !Objects.equals(bug.getAcceptor(), current.getAcceptor());
        if (acceptorChanged) {
            spaceAccessService.assertAcceptorMember(targetSpaceId, bug.getAcceptor());
        }
        businessStatusDomainService.checkEditable(BusinessStatusType.BUG, current.getStatus());
        if (Objects.nonNull(bug.getStatus()) && !Objects.equals(bug.getStatus(), current.getStatus())) {
            statusTransitionDomainService.assertCanTransit(BusinessStatusType.BUG, current.getStatus(),
                    bug.getStatus(), StatusAction.USER_UPDATE);
        }
        boolean updated = bugRepository.updateBug(bug);
        if (updated) {
            Integer targetStatus = Objects.nonNull(bug.getStatus()) ? bug.getStatus() : current.getStatus();
            String targetIterationId = Objects.nonNull(bug.getIterationId())
                    ? bug.getIterationId() : current.getIterationId();
            iterationService.autoStartIteration(BusinessStatusType.BUG, targetStatus, targetIterationId);
        }
        return updated;
    }

    public PageSize<BugBO> getBugPage(Integer page, Integer size, String name, Integer status, String spaceId,
                                      String iterationId, String acceptor, Integer type) {
        String userId = authService.getCurrentUserId();
        List<String> accessibleSpaceIds = spaceAccessService.getAccessibleSpaceIds(userId);
        BugQueryBO bugQueryBO = BugQueryBO.builder().page(page).size(size).name(name).proposer(userId)
                .acceptor(acceptor).iterationId(iterationId).status(status).spaceId(spaceId)
                .spaceIds(accessibleSpaceIds).build();
        bugQueryBO.handleQueryType(type, userId);
        return bugRepository.getUserBugs(bugQueryBO);
    }

    public BugDetailDto getBug(String bugId) {
        BugBO bug = bugRepository.getBug(bugId);
        if (Objects.isNull(bug)) {
            log.info("bug detail not find ={}", bugId);
            throw new ApiException(ErrorCode.BUG_NOT_EXIST);
        }
        spaceAccessService.assertMember(bug.getSpaceId());
        BugDetailDto bugDetailDto = OrikaUtil.convert(bug, BugDetailDto.class);
        UserBO proposer = userRepository.getUserByUserId(bug.getProposer());
        Optional.ofNullable(proposer).ifPresent(p -> bugDetailDto.setProposerName(displayName(p)));
        UserBO acceptor = userRepository.getUserByUserId(bug.getAcceptor());
        Optional.ofNullable(acceptor).ifPresent(a -> bugDetailDto.setAcceptorName(displayName(a)));
        return bugDetailDto;
    }

    private String displayName(UserBO user) {
        return StringUtils.defaultIfBlank(user.getNickName(), user.getUserName());
    }

    public Boolean deleteBug(String bugId) {
        BugBO bug = bugRepository.getBug(bugId);
        if (Objects.isNull(bug)) {
            log.info("bug not find bugId={}", bugId);
            throw new ApiException(ErrorCode.BUG_NOT_EXIST);
        }
        spaceAccessService.assertMember(bug.getSpaceId());

        boolean completeStatus = businessStatusDomainService.isUnchangeable(WorkItemType.BUG, bug.getStatus());
        List<CodeChangeView> codeChanges = codeChangeReader.listByRelation(bugId,
                RelationType.BUG.getType());
        if (CollectionUtils.isNotEmpty(codeChanges) && !completeStatus) {
            log.info("bug has bind branch bugId={}", bugId);
            throw new ApiException(ErrorCode.BUG_HAS_BIND_BRANCH);
        }
        return bugRepository.deleteBug(bugId);
    }

    public PageSize<BugBO> getUserRelatedBugs(Integer page, Integer size, Integer status, String name) {
        String userId = authService.getCurrentUserId();
        List<String> accessibleSpaceIds = spaceAccessService.getAccessibleSpaceIds(userId);
        BugQueryBO bugQueryBO = BugQueryBO.builder()
                .page(page)
                .size(size)
                .acceptor(userId)
                .name(name)
                .status(status)
                .spaceIds(accessibleSpaceIds)
                .build();
        return bugRepository.getUserRelatedBugs(bugQueryBO);
    }

    public List<BusinessStatusBO> getBugStatuses() {
        return businessStatusRepository.getBugStatuses();
    }

    public List<BugBO> getIterationBugs(String iterationId) {
        iterationService.getIteration(iterationId);
        return bugRepository.getIterationBugs(iterationId);
    }

    public List<BusinessStatusBO> getBugTags() {
        return businessStatusRepository.getBugTags();
    }
}
