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
import com.zj.demand.entity.BusinessDictionaryDto;
import com.zj.demand.entity.DemandDetailDto;
import com.zj.demand.entity.DemandDto;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.entity.bo.demand.BusinessStatusBO;
import com.zj.domain.entity.bo.demand.DemandBO;
import com.zj.domain.entity.bo.demand.DemandQueryBO;
import com.zj.domain.entity.enums.BusinessStatusType;
import com.zj.domain.entity.enums.RelationType;
import com.zj.domain.entity.enums.StatusAction;
import com.zj.domain.entity.enums.WorkItemType;
import com.zj.domain.repository.auth.IUserQueryRepository;
import com.zj.domain.repository.demand.IBusinessStatusQueryRepository;
import com.zj.domain.repository.demand.IDemandCommandRepository;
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
public class DemandService {

    private final IAuthService authService;
    private final IDemandCommandRepository demandRepository;
    private final UniqueIdService uniqueIdService;
    private final IUserQueryRepository userRepository;
    private final IBusinessStatusQueryRepository businessStatusRepository;
    private final ICodeChangeReader codeChangeReader;
    private final IterationService iterationService;
    private final BusinessStatusDomainService businessStatusDomainService;
    private final StatusTransitionDomainService statusTransitionDomainService;
    private final SpaceAccessService spaceAccessService;

    public DemandService(IAuthService authService, IDemandCommandRepository demandRepository,
                         UniqueIdService uniqueIdService, IUserQueryRepository userRepository,
                         IBusinessStatusQueryRepository businessStatusRepository, ICodeChangeReader codeChangeReader,
                         IterationService iterationService, BusinessStatusDomainService businessStatusDomainService,
                         StatusTransitionDomainService statusTransitionDomainService,
                         SpaceAccessService spaceAccessService) {
        this.authService = authService;
        this.demandRepository = demandRepository;
        this.uniqueIdService = uniqueIdService;
        this.userRepository = userRepository;
        this.businessStatusRepository = businessStatusRepository;
        this.codeChangeReader = codeChangeReader;
        this.iterationService = iterationService;
        this.businessStatusDomainService = businessStatusDomainService;
        this.statusTransitionDomainService = statusTransitionDomainService;
        this.spaceAccessService = spaceAccessService;
    }

    public DemandBO createDemand(DemandDto demandDto) {
        if (StringUtils.isBlank(demandDto.getSpaceId())) {
            log.info("create demand spaceId is blank");
            throw new ApiException(ErrorCode.PARAM_VALIDATE_ERROR);
        }
        spaceAccessService.assertMember(demandDto.getSpaceId());
        spaceAccessService.assertAcceptorMember(demandDto.getSpaceId(), demandDto.getAcceptor());
        iterationService.checkIterationUnchangeable(demandDto.getIterationId());
        DemandBO demandBO = OrikaUtil.convert(demandDto, DemandBO.class);
        demandBO.setDemandId(uniqueIdService.getUniqueId());
        UserDetail userDetail = authService.getUserDetail();
        demandBO.setProposer(userDetail.getUserId());
        demandBO.setProposerName(StringUtils.defaultIfBlank(userDetail.getNickName(), userDetail.getUserName()));
        boolean result = demandRepository.createDemand(demandBO);
        if (!result) {
            log.info("create demand error ={}", demandBO.getDemandName());
            throw new ApiException(ErrorCode.DEMAND_CREATE_ERROR);
        }
        return demandBO;
    }

    public PageSize<DemandBO> getDemandPage(Integer page, Integer size, String name, Integer status, String spaceId, String iterationId, String acceptor, Integer type) {
        String currentUserId = authService.getCurrentUserId();
        List<String> accessibleSpaceIds = spaceAccessService.getAccessibleSpaceIds(currentUserId);
        DemandQueryBO demandQueryBO = DemandQueryBO.builder().pageSize(size).page(page).name(name).status(status)
                .spaceId(spaceId).acceptor(acceptor).iterationId(iterationId).proposer(currentUserId)
                .spaceIds(accessibleSpaceIds).build();
        demandQueryBO.handleQueryType(type, currentUserId);
        return demandRepository.getDemandPage(demandQueryBO);
    }

    public PageSize<DemandBO> getUserDemands(Integer page, Integer size, Integer status, String name) {
        String currentUserId = authService.getCurrentUserId();
        List<String> accessibleSpaceIds = spaceAccessService.getAccessibleSpaceIds(currentUserId);
        DemandQueryBO demandQueryBO =
                DemandQueryBO.builder().pageSize(size).page(page).status(status).acceptor(currentUserId).name(name)
                        .spaceIds(accessibleSpaceIds).build();
        return demandRepository.getDemandPage(demandQueryBO);
    }

    @Transactional
    public boolean updateDemand(DemandDto demandDto) {
        DemandBO demand = OrikaUtil.convert(demandDto, DemandBO.class);
        DemandBO current = demandRepository.getDemand(demand.getDemandId());
        if (Objects.isNull(current)) {
            log.info("can not find demand when update ={}", demand.getDemandId());
            throw new ApiException(ErrorCode.DEMAND_NOT_EXIST);
        }
        spaceAccessService.assertMember(current.getSpaceId());
        String targetSpaceId = current.getSpaceId();
        if (StringUtils.isNotBlank(demand.getSpaceId())
                && !Objects.equals(demand.getSpaceId(), current.getSpaceId())) {
            spaceAccessService.assertMember(demand.getSpaceId());
            targetSpaceId = demand.getSpaceId();
        }
        // 只校验本次变更的负责人；历史数据负责人已不在空间内时允许修改其他字段
        boolean acceptorChanged = StringUtils.isNotBlank(demand.getAcceptor())
                && !Objects.equals(demand.getAcceptor(), current.getAcceptor());
        if (acceptorChanged) {
            spaceAccessService.assertAcceptorMember(targetSpaceId, demand.getAcceptor());
        }
        businessStatusDomainService.checkEditable(BusinessStatusType.DEMAND, current.getStatus());
        if (Objects.nonNull(demand.getStatus()) && !Objects.equals(demand.getStatus(), current.getStatus())) {
            statusTransitionDomainService.assertCanTransit(BusinessStatusType.DEMAND, current.getStatus(),
                    demand.getStatus(), StatusAction.USER_UPDATE);
        }
        boolean updated = demandRepository.updateDemand(demand);
        if (updated) {
            Integer targetStatus = Objects.nonNull(demand.getStatus()) ? demand.getStatus() : current.getStatus();
            String targetIterationId = Objects.nonNull(demand.getIterationId())
                    ? demand.getIterationId() : current.getIterationId();
            iterationService.autoStartIteration(BusinessStatusType.DEMAND, targetStatus, targetIterationId);
        }
        return updated;
    }

    public DemandDetailDto getDemand(String demandId) {
        DemandBO demand = demandRepository.getDemand(demandId);
        if (Objects.isNull(demand)) {
            log.info("can not find demand ={}", demandId);
            throw new ApiException(ErrorCode.DEMAND_NOT_EXIST);
        }
        spaceAccessService.assertMember(demand.getSpaceId());
        DemandDetailDto demandDetailDto = OrikaUtil.convert(demand, DemandDetailDto.class);
        UserBO proposer = userRepository.getUserByUserId(demand.getProposer());
        Optional.ofNullable(proposer).ifPresent(p -> demandDetailDto.setProposerName(displayName(p)));
        UserBO acceptor = userRepository.getUserByUserId(demand.getAcceptor());
        Optional.ofNullable(acceptor).ifPresent(a -> demandDetailDto.setAcceptorName(displayName(a)));
        return demandDetailDto;
    }

    private String displayName(UserBO user) {
        return StringUtils.defaultIfBlank(user.getNickName(), user.getUserName());
    }

    public Boolean deleteDemand(String demandId) {
        DemandBO demand = demandRepository.getDemand(demandId);
        if (Objects.isNull(demand)) {
            log.info("demand not find demandId={}", demandId);
            throw new ApiException(ErrorCode.DEMAND_NOT_EXIST);
        }
        spaceAccessService.assertMember(demand.getSpaceId());

        boolean completeStatus = businessStatusDomainService.isUnchangeable(WorkItemType.STORY,
                demand.getStatus());
        List<CodeChangeView> codeChanges = codeChangeReader.listByRelation(demandId, RelationType.DEMAND.getType());
        if (CollectionUtils.isNotEmpty(codeChanges) && !completeStatus) {
            log.info("demand has bind branch demandId={}", demandId);
            throw new ApiException(ErrorCode.DEMAND_HAS_BIND_BRANCH);
        }
        return demandRepository.deleteDemand(demandId);
    }

    public List<DemandBO> getIterationDemands(String iterationId) {
        iterationService.getIteration(iterationId);
        return demandRepository.getIterationDemand(iterationId);
    }

    public List<BusinessDictionaryDto> getDemandStatuses() {
        List<BusinessStatusBO> demandStatuses = businessStatusRepository.getDemandStatuses();
        return OrikaUtil.convertList(demandStatuses, BusinessDictionaryDto.class);
    }

    public List<BusinessDictionaryDto> getDemandTags() {
        List<BusinessStatusBO> demandTags = businessStatusRepository.getDemandTags();
        return OrikaUtil.convertList(demandTags, BusinessDictionaryDto.class);
    }

    public List<BusinessDictionaryDto> getCustomerValues() {
        List<BusinessStatusBO> businessStatusList = businessStatusRepository.getCustomerValues();
        return OrikaUtil.convertList(businessStatusList, BusinessDictionaryDto.class);
    }
}
