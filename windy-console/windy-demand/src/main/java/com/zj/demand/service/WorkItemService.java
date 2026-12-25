package com.zj.demand.service;

import com.zj.contract.interaction.auth.IAuthService;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.PageSize;
import com.zj.demand.entity.BatchWorkItemDeleteDto;
import com.zj.demand.entity.BatchWorkItemStatusDto;
import com.zj.demand.entity.WorkItemCountDto;
import com.zj.demand.entity.WorkItemDto;
import com.zj.demand.entity.WorkItemGroupCountDto;
import com.zj.demand.entity.WorkItemQueryDto;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.entity.bo.demand.BugBO;
import com.zj.domain.entity.bo.demand.BusinessStatusBO;
import com.zj.domain.entity.bo.demand.DemandBO;
import com.zj.domain.entity.bo.demand.IterationBO;
import com.zj.domain.entity.bo.demand.SpaceBO;
import com.zj.domain.entity.bo.demand.WorkItemQueryBO;
import com.zj.domain.entity.enums.BugStatus;
import com.zj.domain.entity.enums.BusinessStatusType;
import com.zj.domain.entity.enums.DemandStatus;
import com.zj.domain.entity.enums.StatusAction;
import com.zj.domain.entity.enums.WorkItemScope;
import com.zj.domain.entity.enums.WorkItemType;
import com.zj.domain.repository.auth.IUserQueryRepository;
import com.zj.domain.repository.demand.IBugCommandRepository;
import com.zj.domain.repository.demand.IBusinessStatusQueryRepository;
import com.zj.domain.repository.demand.IDemandCommandRepository;
import com.zj.domain.repository.demand.ISpaceQueryRepository;
import com.zj.domain.repository.demand.IterationQueryRepository;
import com.zj.domain.service.demand.BusinessStatusDomainService;
import com.zj.domain.service.demand.StatusTransitionDomainService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 个人工作台：需求 / 缺陷统一列表、角标、分组计数与批量操作。
 *
 * <p>列表不分页取数：工作台需要按父层级建树、空值恒定末位排序以及跨页计数，
 * 排序与分页统一在内存完成，分页只切根节点，子节点随根节点整棵返回。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Service
public class WorkItemService {

    private static final String GROUP_BY_SPACE = "space";

    private static final String GROUP_BY_LEVEL = "level";

    private static final String DEFAULT_SPACE_NAME = "默认空间";

    private static final int DEFAULT_PAGE_SIZE = 10;

    private static final Set<Integer> DEMAND_NOT_HANDLE_STATUS = DemandStatus.getNotHandleDemands().stream()
            .map(DemandStatus::getType).collect(Collectors.toSet());

    private static final Set<Integer> BUG_NOT_HANDLE_STATUS = BugStatus.getNotHandleBugs().stream()
            .map(BugStatus::getType).collect(Collectors.toSet());

    private final IDemandCommandRepository demandRepository;
    private final IBugCommandRepository bugRepository;
    private final ISpaceQueryRepository spaceRepository;
    private final IterationQueryRepository iterationRepository;
    private final IBusinessStatusQueryRepository businessStatusRepository;
    private final IUserQueryRepository userRepository;
    private final IAuthService authService;
    private final SpaceAccessService spaceAccessService;
    private final DemandService demandService;
    private final BugService bugService;
    private final IterationService iterationService;
    private final BusinessStatusDomainService businessStatusDomainService;
    private final StatusTransitionDomainService statusTransitionDomainService;

    public WorkItemService(IDemandCommandRepository demandRepository, IBugCommandRepository bugRepository,
                           ISpaceQueryRepository spaceRepository, IterationQueryRepository iterationRepository,
                           IBusinessStatusQueryRepository businessStatusRepository,
                           IUserQueryRepository userRepository, IAuthService authService,
                           DemandService demandService, BugService bugService,
                           IterationService iterationService,
                           BusinessStatusDomainService businessStatusDomainService,
                           StatusTransitionDomainService statusTransitionDomainService,
                           SpaceAccessService spaceAccessService) {
        this.demandRepository = demandRepository;
        this.bugRepository = bugRepository;
        this.spaceRepository = spaceRepository;
        this.iterationRepository = iterationRepository;
        this.businessStatusRepository = businessStatusRepository;
        this.userRepository = userRepository;
        this.authService = authService;
        this.demandService = demandService;
        this.bugService = bugService;
        this.iterationService = iterationService;
        this.businessStatusDomainService = businessStatusDomainService;
        this.statusTransitionDomainService = statusTransitionDomainService;
        this.spaceAccessService = spaceAccessService;
    }

    public PageSize<WorkItemDto> getWorkItems(WorkItemQueryDto queryDto) {
        WorkItemType type = parseType(queryDto.getType());
        WorkItemScope scope = WorkItemScope.convert(queryDto.getScope());
        PageSize<WorkItemDto> pageSize = new PageSize<>();
        if (scope.isEmptyScope()) {
            pageSize.setTotal(0);
            pageSize.setData(new ArrayList<>());
            return pageSize;
        }
        String currentUserId = authService.getCurrentUserId();
        List<String> accessibleSpaceIds = spaceAccessService.getAccessibleSpaceIds(currentUserId);
        if (accessibleSpaceIds.isEmpty() || (StringUtils.isNotBlank(queryDto.getSpaceId())
                && !accessibleSpaceIds.contains(queryDto.getSpaceId()))) {
            pageSize.setTotal(0);
            pageSize.setData(new ArrayList<>());
            return pageSize;
        }
        List<WorkItemDto> items = listWorkItems(type,
                buildQuery(queryDto, scope, currentUserId, accessibleSpaceIds));
        enrich(items, type);
        Comparator<WorkItemDto> comparator = buildComparator(queryDto.getSortBy(), queryDto.getSortOrder());
        List<WorkItemDto> roots = buildTree(items, comparator);
        roots.sort(comparator);

        int page = normalizePage(queryDto.getPage());
        int size = normalizeSize(queryDto.getSize());
        int fromIndex = (page - 1) * size;
        pageSize.setTotal(roots.size());
        if (fromIndex >= roots.size()) {
            pageSize.setData(new ArrayList<>());
            return pageSize;
        }
        int toIndex = Math.min(fromIndex + size, roots.size());
        pageSize.setData(new ArrayList<>(roots.subList(fromIndex, toIndex)));
        return pageSize;
    }

    public WorkItemCountDto getCounts(String type, String spaceId) {
        WorkItemType workItemType = parseType(type);
        String currentUserId = authService.getCurrentUserId();
        List<String> accessibleSpaceIds = spaceAccessService.getAccessibleSpaceIds(currentUserId);
        if (accessibleSpaceIds.isEmpty() || (StringUtils.isNotBlank(spaceId)
                && !accessibleSpaceIds.contains(spaceId))) {
            return new WorkItemCountDto(0, 0, 0, 0);
        }
        List<WorkItemDto> items = listWorkItems(workItemType, WorkItemQueryBO.builder()
                .spaceId(spaceId).spaceIds(accessibleSpaceIds).scope(WorkItemScope.ALL)
                .currentUserId(currentUserId).build());
        int todo = 0;
        int done = 0;
        int created = 0;
        for (WorkItemDto item : items) {
            boolean mine = Objects.equals(currentUserId, item.getAcceptor());
            boolean itemDone = isDone(workItemType, item.getStatus());
            if (mine && !itemDone) {
                todo++;
            }
            if (mine && itemDone) {
                done++;
            }
            if (Objects.equals(currentUserId, item.getProposer())) {
                created++;
            }
        }
        return new WorkItemCountDto(todo, done, created, items.size());
    }

    public List<WorkItemGroupCountDto> getGroupCounts(WorkItemQueryDto queryDto) {
        WorkItemType type = parseType(queryDto.getType());
        WorkItemScope scope = WorkItemScope.convert(queryDto.getScope());
        if (scope.isEmptyScope()) {
            return Collections.emptyList();
        }
        String currentUserId = authService.getCurrentUserId();
        List<String> accessibleSpaceIds = spaceAccessService.getAccessibleSpaceIds(currentUserId);
        if (accessibleSpaceIds.isEmpty() || (StringUtils.isNotBlank(queryDto.getSpaceId())
                && !accessibleSpaceIds.contains(queryDto.getSpaceId()))) {
            return Collections.emptyList();
        }
        List<WorkItemDto> items = listWorkItems(type,
                buildQuery(queryDto, scope, currentUserId, accessibleSpaceIds));
        enrich(items, type);

        String groupBy = StringUtils.defaultIfBlank(queryDto.getGroupBy(), GROUP_BY_SPACE);
        Map<String, Integer> counts = new LinkedHashMap<>();
        Map<String, String> labels = new HashMap<>();
        for (WorkItemDto item : items) {
            String key = groupKey(item, groupBy);
            counts.merge(key, 1, Integer::sum);
            labels.putIfAbsent(key, groupLabel(item, groupBy));
        }
        return counts.entrySet().stream()
                .map(entry -> new WorkItemGroupCountDto(entry.getKey(), labels.get(entry.getKey()), entry.getValue()))
                .sorted(Comparator.comparing(WorkItemGroupCountDto::getCount).reversed()
                        .thenComparing(WorkItemGroupCountDto::getKey))
                .collect(Collectors.toList());
    }

    /**
     * 批量改状态：应用层编排查询、字典校验与错误组装，终态与迁移规则由领域服务判定
     */
    @Transactional
    public Boolean batchUpdateStatus(BatchWorkItemStatusDto statusDto) {
        WorkItemType type = parseType(statusDto.getType());
        if (CollectionUtils.isEmpty(statusDto.getIds()) || Objects.isNull(statusDto.getStatus())) {
            log.info("batch update status param invalid, type={}", statusDto.getType());
            throw new ApiException(ErrorCode.PARAM_VALIDATE_ERROR);
        }
        if (WorkItemType.STORY == type) {
            return batchUpdateDemandStatus(statusDto.getIds(), statusDto.getStatus());
        }
        return batchUpdateBugStatus(statusDto.getIds(), statusDto.getStatus());
    }

    private boolean batchUpdateDemandStatus(List<String> demandIds, Integer targetStatus) {
        BusinessStatusBO status = businessStatusRepository.getStatus(BusinessStatusType.DEMAND, targetStatus);
        if (Objects.isNull(status)) {
            log.info("demand status not match dictionary, status={}", targetStatus);
            throw new ApiException(ErrorCode.PARAM_VALIDATE_ERROR);
        }
        List<String> distinctIds = distinctIds(demandIds);
        if (CollectionUtils.isEmpty(distinctIds)) {
            return demandRepository.batchUpdateStatus(demandIds, targetStatus);
        }
        List<DemandBO> demands = demandRepository.getDemandsByIds(distinctIds);
        assertAccessibleSpaceIds(demands.stream().map(DemandBO::getSpaceId).collect(Collectors.toList()));
        List<String> unchangeableNames = demands.stream()
                .filter(demand -> businessStatusDomainService.isUnchangeable(BusinessStatusType.DEMAND,
                        demand.getStatus()))
                .map(this::demandItemName)
                .collect(Collectors.toList());
        if (CollectionUtils.isNotEmpty(unchangeableNames)) {
            log.info("demand status is unchangeable, names={}", unchangeableNames);
            throw new ApiException(ErrorCode.WORK_ITEM_STATUS_UNCHANGEABLE_ERROR,
                    String.join("、", unchangeableNames));
        }
        List<String> invalidTransitionNames = demands.stream()
                .filter(demand -> Objects.nonNull(demand.getStatus())
                        && !Objects.equals(demand.getStatus(), targetStatus)
                        && !statusTransitionDomainService.canTransit(BusinessStatusType.DEMAND,
                        demand.getStatus(), targetStatus, StatusAction.BATCH_UPDATE))
                .map(this::demandItemName)
                .collect(Collectors.toList());
        if (CollectionUtils.isNotEmpty(invalidTransitionNames)) {
            log.info("demand status transition not allowed, names={}", invalidTransitionNames);
            throw new ApiException(ErrorCode.WORK_ITEM_STATUS_TRANSITION_ERROR,
                    String.join("、", invalidTransitionNames));
        }
        boolean updated = demandRepository.batchUpdateStatus(demandIds, targetStatus);
        if (updated) {
            iterationService.autoStartIterations(BusinessStatusType.DEMAND, targetStatus,
                    demands.stream().map(DemandBO::getIterationId).collect(Collectors.toList()));
        }
        return updated;
    }

    private boolean batchUpdateBugStatus(List<String> bugIds, Integer targetStatus) {
        BusinessStatusBO status = businessStatusRepository.getStatus(BusinessStatusType.BUG, targetStatus);
        if (Objects.isNull(status)) {
            log.info("bug status not match dictionary, status={}", targetStatus);
            throw new ApiException(ErrorCode.PARAM_VALIDATE_ERROR);
        }
        List<String> distinctIds = distinctIds(bugIds);
        if (CollectionUtils.isEmpty(distinctIds)) {
            return bugRepository.batchUpdateStatus(bugIds, targetStatus);
        }
        List<BugBO> bugs = bugRepository.getBugsByIds(distinctIds);
        assertAccessibleSpaceIds(bugs.stream().map(BugBO::getSpaceId).collect(Collectors.toList()));
        List<String> unchangeableNames = bugs.stream()
                .filter(bug -> businessStatusDomainService.isUnchangeable(BusinessStatusType.BUG, bug.getStatus()))
                .map(this::bugItemName)
                .collect(Collectors.toList());
        if (CollectionUtils.isNotEmpty(unchangeableNames)) {
            log.info("bug status is unchangeable, names={}", unchangeableNames);
            throw new ApiException(ErrorCode.WORK_ITEM_STATUS_UNCHANGEABLE_ERROR,
                    String.join("、", unchangeableNames));
        }
        List<String> invalidTransitionNames = bugs.stream()
                .filter(bug -> Objects.nonNull(bug.getStatus())
                        && !Objects.equals(bug.getStatus(), targetStatus)
                        && !statusTransitionDomainService.canTransit(BusinessStatusType.BUG,
                        bug.getStatus(), targetStatus, StatusAction.BATCH_UPDATE))
                .map(this::bugItemName)
                .collect(Collectors.toList());
        if (CollectionUtils.isNotEmpty(invalidTransitionNames)) {
            log.info("bug status transition not allowed, names={}", invalidTransitionNames);
            throw new ApiException(ErrorCode.WORK_ITEM_STATUS_TRANSITION_ERROR,
                    String.join("、", invalidTransitionNames));
        }
        boolean updated = bugRepository.batchUpdateStatus(bugIds, targetStatus);
        if (updated) {
            iterationService.autoStartIterations(BusinessStatusType.BUG, targetStatus,
                    bugs.stream().map(BugBO::getIterationId).collect(Collectors.toList()));
        }
        return updated;
    }

    private List<String> distinctIds(List<String> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return Collections.emptyList();
        }
        return ids.stream().filter(Objects::nonNull).map(String::trim).filter(id -> !id.isEmpty())
                .distinct().collect(Collectors.toList());
    }

    private void assertAccessibleSpaceIds(List<String> spaceIds) {
        List<String> accessibleSpaceIds = spaceAccessService.getAccessibleSpaceIds(
                authService.getCurrentUserId());
        boolean forbidden = spaceIds.stream().filter(StringUtils::isNotBlank)
                .anyMatch(spaceId -> !accessibleSpaceIds.contains(spaceId));
        if (forbidden) {
            log.info("work item space not accessible, spaceIds={}", spaceIds);
            throw new ApiException(ErrorCode.USER_NOT_HAVE_PERMISSION);
        }
    }

    private String demandItemName(DemandBO demand) {
        String name = demand.getDemandName();
        return (Objects.isNull(name) || name.trim().isEmpty()) ? demand.getDemandId() : name;
    }

    private String bugItemName(BugBO bug) {
        String name = bug.getBugName();
        return (Objects.isNull(name) || name.trim().isEmpty()) ? bug.getBugId() : name;
    }

    /**
     * 批量删除：先删子再删父；单条删除复用需求 / 缺陷业务校验（如绑定分支拦截）
     */
    @Transactional
    public Boolean batchDelete(BatchWorkItemDeleteDto deleteDto) {
        WorkItemType type = parseType(deleteDto.getType());
        if (CollectionUtils.isEmpty(deleteDto.getIds())) {
            log.info("batch delete param invalid, type={}", deleteDto.getType());
            throw new ApiException(ErrorCode.PARAM_VALIDATE_ERROR);
        }
        String currentUserId = authService.getCurrentUserId();
        List<String> distinctIds = distinctIds(deleteDto.getIds());
        if (WorkItemType.STORY == type) {
            assertAccessibleSpaceIds(demandRepository.getDemandsByIds(distinctIds).stream()
                    .map(DemandBO::getSpaceId).collect(Collectors.toList()));
        } else {
            assertAccessibleSpaceIds(bugRepository.getBugsByIds(distinctIds).stream()
                    .map(BugBO::getSpaceId).collect(Collectors.toList()));
        }
        List<String> accessibleSpaceIds = spaceAccessService.getAccessibleSpaceIds(currentUserId);
        List<WorkItemDto> allItems = listWorkItems(type, WorkItemQueryBO.builder().spaceIds(accessibleSpaceIds)
                .scope(WorkItemScope.ALL).currentUserId(currentUserId).build());
        Map<String, WorkItemDto> itemMap = allItems.stream()
                .collect(Collectors.toMap(WorkItemDto::getId, item -> item, (first, second) -> first));
        List<String> deleteOrder = collectDeleteOrder(deleteDto.getIds(), itemMap);
        for (String id : deleteOrder) {
            if (WorkItemType.STORY == type) {
                demandService.deleteDemand(id);
            } else {
                bugService.deleteBug(id);
            }
        }
        log.info("batch delete work items, type={}, size={}", type.getValue(), deleteOrder.size());
        return true;
    }

    private List<WorkItemDto> listWorkItems(WorkItemType type, WorkItemQueryBO query) {
        if (WorkItemType.STORY == type) {
            return demandRepository.queryWorkItems(query).stream().map(this::convertDemand)
                    .collect(Collectors.toList());
        }
        return bugRepository.queryWorkItems(query).stream().map(this::convertBug).collect(Collectors.toList());
    }

    private WorkItemQueryBO buildQuery(WorkItemQueryDto queryDto, WorkItemScope scope, String currentUserId,
                                      List<String> spaceIds) {
        return WorkItemQueryBO.builder().spaceId(queryDto.getSpaceId()).spaceIds(spaceIds)
                .name(queryDto.getName())
                .status(queryDto.getStatus()).level(queryDto.getLevel())
                .createTimeStart(queryDto.getCreateTimeStart()).createTimeEnd(queryDto.getCreateTimeEnd())
                .expectTimeStart(queryDto.getExpectTimeStart()).expectTimeEnd(queryDto.getExpectTimeEnd())
                .acceptor(queryDto.getAcceptor()).currentUserId(currentUserId).scope(scope).build();
    }

    private WorkItemDto convertDemand(DemandBO demand) {
        WorkItemDto item = new WorkItemDto();
        item.setId(demand.getDemandId());
        item.setType(WorkItemType.STORY.getValue());
        item.setTitle(demand.getDemandName());
        item.setStatus(demand.getStatus());
        item.setLevel(demand.getLevel());
        item.setIterationId(demand.getIterationId());
        item.setExpectTime(Optional.ofNullable(demand.getExpectTime()).orElse(0L));
        item.setStartTime(demand.getStartTime());
        item.setCreateTime(demand.getCreateTime());
        item.setUpdateTime(demand.getUpdateTime());
        item.setProposer(demand.getProposer());
        item.setProposerName(demand.getProposerName());
        item.setAcceptor(demand.getAcceptor());
        item.setAcceptorName(demand.getAcceptorName());
        item.setSpaceId(demand.getSpaceId());
        item.setTags(demand.getTag());
        item.setParentId(StringUtils.defaultString(demand.getParentId()));
        return item;
    }

    private WorkItemDto convertBug(BugBO bug) {
        WorkItemDto item = new WorkItemDto();
        item.setId(bug.getBugId());
        item.setType(WorkItemType.BUG.getValue());
        item.setTitle(bug.getBugName());
        item.setStatus(bug.getStatus());
        item.setLevel(bug.getLevel());
        item.setIterationId(bug.getIterationId());
        item.setExpectTime(Optional.ofNullable(bug.getExpectTime()).orElse(0L));
        item.setStartTime(bug.getStartTime());
        item.setCreateTime(bug.getCreateTime());
        item.setUpdateTime(bug.getUpdateTime());
        item.setProposer(bug.getProposer());
        item.setProposerName(bug.getProposerName());
        item.setAcceptor(bug.getAcceptor());
        item.setAcceptorName(bug.getAcceptorName());
        item.setSpaceId(bug.getSpaceId());
        item.setTags(bug.getTags());
        item.setParentId(StringUtils.defaultString(bug.getParentId()));
        return item;
    }

    /**
     * 补全展示字段：空间名、迭代名、状态字典、处理人与逾期标记
     */
    private void enrich(List<WorkItemDto> items, WorkItemType type) {
        if (CollectionUtils.isEmpty(items)) {
            return;
        }
        Map<String, String> spaceNames = spaceRepository.getSpaceList().stream()
                .filter(space -> StringUtils.isNotBlank(space.getSpaceId()))
                .collect(Collectors.toMap(SpaceBO::getSpaceId,
                        space -> StringUtils.defaultString(space.getSpaceName()), (first, second) -> first));

        List<String> iterationIds = items.stream().map(WorkItemDto::getIterationId)
                .filter(StringUtils::isNotBlank).distinct().collect(Collectors.toList());
        Map<String, String> iterationNames = iterationIds.isEmpty() ? Collections.emptyMap()
                : iterationRepository.getIterationsByIds(iterationIds).stream()
                .collect(Collectors.toMap(IterationBO::getIterationId,
                        iteration -> StringUtils.defaultString(iteration.getName()), (first, second) -> first));

        Set<String> userIds = new HashSet<>();
        items.forEach(item -> {
            if (StringUtils.isNotBlank(item.getAcceptor())) {
                userIds.add(item.getAcceptor());
            }
            if (StringUtils.isNotBlank(item.getProposer())) {
                userIds.add(item.getProposer());
            }
        });
        Map<String, UserBO> userMap = userIds.isEmpty() ? Collections.emptyMap()
                : userRepository.getUserByUserList(new ArrayList<>(userIds)).stream()
                .collect(Collectors.toMap(UserBO::getUserId, user -> user, (first, second) -> first));

        Map<Integer, BusinessStatusBO> statusMap = statuses(type).stream()
                .filter(status -> Objects.nonNull(status.getValue()))
                .collect(Collectors.toMap(BusinessStatusBO::getValue, status -> status, (first, second) -> first));

        long currentTime = System.currentTimeMillis();
        for (WorkItemDto item : items) {
            item.setSpaceName(spaceNames.getOrDefault(item.getSpaceId(), ""));
            item.setIterationName(iterationNames.getOrDefault(item.getIterationId(), ""));
            UserBO acceptor = userMap.get(item.getAcceptor());
            if (Objects.nonNull(acceptor)) {
                item.setAcceptorName(displayName(acceptor));
            }
            UserBO proposer = userMap.get(item.getProposer());
            if (Objects.nonNull(proposer)) {
                item.setProposerName(displayName(proposer));
            }
            BusinessStatusBO status = statusMap.get(item.getStatus());
            if (Objects.nonNull(status)) {
                item.setStatusName(status.getStatusName());
                item.setStatusColor(status.getStatusColor());
            }
            item.setOverdue(isOverdue(item, type, currentTime));
        }
    }

    private String displayName(UserBO user) {
        return StringUtils.defaultIfBlank(user.getNickName(), user.getUserName());
    }

    private boolean isOverdue(WorkItemDto item, WorkItemType type, long currentTime) {
        Long expectTime = item.getExpectTime();
        return Objects.nonNull(expectTime) && expectTime > 0 && expectTime < currentTime
                && !isDone(type, item.getStatus());
    }

    /**
     * 建树：父节点不在结果集的子节点上浮为顶层；父链成环的脏数据同样上浮，避免整棵子树丢失
     */
    private List<WorkItemDto> buildTree(List<WorkItemDto> items, Comparator<WorkItemDto> comparator) {
        Map<String, WorkItemDto> itemMap = new HashMap<>();
        for (WorkItemDto item : items) {
            itemMap.put(item.getId(), item);
        }
        List<WorkItemDto> roots = new ArrayList<>();
        for (WorkItemDto item : items) {
            WorkItemDto parent = StringUtils.isBlank(item.getParentId()) ? null
                    : itemMap.get(item.getParentId());
            if (Objects.isNull(parent)) {
                item.setParentId("");
                roots.add(item);
            } else {
                parent.getChildren().add(item);
            }
        }
        promoteCycleItems(items, roots);
        for (WorkItemDto item : items) {
            item.setChildCount(item.getChildren().size());
            item.getChildren().sort(comparator);
        }
        return roots;
    }

    private void promoteCycleItems(List<WorkItemDto> items, List<WorkItemDto> roots) {
        Set<String> reachable = roots.stream().map(WorkItemDto::getId).collect(Collectors.toSet());
        Deque<WorkItemDto> stack = new ArrayDeque<>(roots);
        while (!stack.isEmpty()) {
            WorkItemDto node = stack.pop();
            for (WorkItemDto child : node.getChildren()) {
                if (reachable.add(child.getId())) {
                    stack.push(child);
                }
            }
        }
        for (WorkItemDto item : items) {
            if (reachable.contains(item.getId())) {
                continue;
            }
            log.warn("work item parent chain is invalid, promote to root, id={}", item.getId());
            item.setParentId("");
            item.getChildren().clear();
            roots.add(item);
        }
    }

    /**
     * 统一排序：空值 / 0 无论升降序都排在最后，其余按选择字段排序，同值回退到创建时间倒序
     */
    private Comparator<WorkItemDto> buildComparator(String sortBy, String sortOrder) {
        boolean desc = "desc".equalsIgnoreCase(sortOrder);
        Function<WorkItemDto, Long> extractor = sortValueExtractor(sortBy);
        Comparator<WorkItemDto> valueComparator =
                Comparator.comparingLong((WorkItemDto item) -> nullToZero(extractor.apply(item)));
        if (desc) {
            valueComparator = valueComparator.reversed();
        }
        return Comparator.comparing((WorkItemDto item) -> isUnset(extractor.apply(item)))
                .thenComparing(valueComparator)
                .thenComparing(WorkItemDto::getCreateTime, Comparator.nullsLast(Comparator.<Long>reverseOrder()))
                .thenComparing(WorkItemDto::getId);
    }

    private Function<WorkItemDto, Long> sortValueExtractor(String sortBy) {
        if ("createTime".equalsIgnoreCase(sortBy)) {
            return WorkItemDto::getCreateTime;
        }
        if ("updateTime".equalsIgnoreCase(sortBy)) {
            return WorkItemDto::getUpdateTime;
        }
        if ("level".equalsIgnoreCase(sortBy)) {
            return item -> Objects.isNull(item.getLevel()) ? 0L : item.getLevel().longValue();
        }
        return WorkItemDto::getExpectTime;
    }

    private boolean isUnset(Long value) {
        return Objects.isNull(value) || value == 0L;
    }

    private long nullToZero(Long value) {
        return Objects.isNull(value) ? 0L : value;
    }

    private String groupKey(WorkItemDto item, String groupBy) {
        if (GROUP_BY_LEVEL.equalsIgnoreCase(groupBy)) {
            return Objects.isNull(item.getLevel()) ? "0" : String.valueOf(item.getLevel());
        }
        return StringUtils.defaultString(item.getSpaceId());
    }

    private String groupLabel(WorkItemDto item, String groupBy) {
        if (GROUP_BY_LEVEL.equalsIgnoreCase(groupBy)) {
            return levelLabel(item.getLevel());
        }
        return StringUtils.defaultIfBlank(item.getSpaceName(), DEFAULT_SPACE_NAME);
    }

    private String levelLabel(Integer level) {
        if (Objects.isNull(level)) {
            return "未设置优先级";
        }
        switch (level) {
            case 1:
                return "高优先级";
            case 2:
                return "中优先级";
            case 3:
                return "低优先级";
            default:
                return "未设置优先级";
        }
    }

    /**
     * 子节点先删、父节点后删；入参里已不存在的条目直接跳过，重复删除不报错
     */
    private List<String> collectDeleteOrder(List<String> rootIds, Map<String, WorkItemDto> itemMap) {
        Map<String, List<String>> childrenIndex = new HashMap<>();
        itemMap.values().forEach(item -> {
            if (StringUtils.isNotBlank(item.getParentId())) {
                childrenIndex.computeIfAbsent(item.getParentId(), key -> new ArrayList<>()).add(item.getId());
            }
        });
        Set<String> visited = new LinkedHashSet<>();
        List<String> deleteOrder = new ArrayList<>();
        for (String id : rootIds) {
            if (!itemMap.containsKey(id)) {
                log.info("work item not exist when batch delete, id={}", id);
                continue;
            }
            collectChildrenFirst(id, childrenIndex, visited, deleteOrder);
        }
        return deleteOrder;
    }

    private void collectChildrenFirst(String id, Map<String, List<String>> childrenIndex, Set<String> visited,
                                      List<String> deleteOrder) {
        if (!visited.add(id)) {
            return;
        }
        for (String childId : childrenIndex.getOrDefault(id, Collections.emptyList())) {
            collectChildrenFirst(childId, childrenIndex, visited, deleteOrder);
        }
        deleteOrder.add(id);
    }

    private WorkItemType parseType(String type) {
        WorkItemType workItemType = WorkItemType.convert(type);
        if (Objects.isNull(workItemType)) {
            log.info("unsupported work item type={}", type);
            throw new ApiException(ErrorCode.PARAM_VALIDATE_ERROR);
        }
        return workItemType;
    }

    private List<BusinessStatusBO> statuses(WorkItemType type) {
        if (WorkItemType.STORY == type) {
            return businessStatusRepository.getDemandStatuses();
        }
        return businessStatusRepository.getBugStatuses();
    }

    private boolean isDone(WorkItemType type, Integer status) {
        if (Objects.isNull(status)) {
            return false;
        }
        Set<Integer> notHandleStatus = WorkItemType.STORY == type ? DEMAND_NOT_HANDLE_STATUS
                : BUG_NOT_HANDLE_STATUS;
        return !notHandleStatus.contains(status);
    }

    private int normalizePage(Integer page) {
        return Objects.isNull(page) || page < 1 ? 1 : page;
    }

    private int normalizeSize(Integer size) {
        return Objects.isNull(size) || size < 1 ? DEFAULT_PAGE_SIZE : size;
    }
}
