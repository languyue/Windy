package com.zj.domain.service.demand;

import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.demand.BusinessStatusBO;
import com.zj.domain.entity.enums.BusinessStatusType;
import com.zj.domain.entity.enums.StatusAction;
import com.zj.domain.repository.demand.IBusinessStatusQueryRepository;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 业务状态迁移规则领域服务。
 *
 * <p>按业务类型维护显式的流转矩阵，区分人工作业与系统动作：
 * 人工更新 / 批量更新只能按人工矩阵流转，需求与缺陷的最终成功态
 * （已验收 / 已发布）只能由对应系统事件推进；同状态视为不变更直接放行。</p>
 *
 * @author guyuelan
 */
public class StatusTransitionDomainService {

    private static final int DEMAND_NOT_HANDLE = 1;
    private static final int DEMAND_ACCEPTED = 2;
    private static final int DEMAND_WORKING = 3;
    private static final int DEMAND_WAIT_TEST = 4;
    private static final int DEMAND_PUBLISHED = 5;
    private static final int DEMAND_REFUSED = 6;
    private static final int DEMAND_ACCEPT_FAILED = 7;
    private static final int DEMAND_ACCEPT_PASSED = 8;

    private static final int BUG_NOT_HANDLE = 1;
    private static final int BUG_WORKING = 2;
    private static final int BUG_TESTING = 3;
    private static final int BUG_REJECT = 4;
    private static final int BUG_PASS = 5;
    private static final int BUG_PUBLISHED = 6;

    private static final int ITERATION_NOT_HANDLE = 1;
    private static final int ITERATION_WORKING = 2;
    private static final int ITERATION_CANCELED = 3;
    private static final int ITERATION_COMPLETE = 4;

    private static final int WORK_NOT_HANDLE = 1;
    private static final int WORK_WORKING = 2;
    private static final int WORK_COMPLETE = 3;
    private static final int WORK_PAUSE = 4;

    private static final Map<BusinessStatusType, Map<StatusAction, Map<Integer, Set<Integer>>>> TRANSITIONS =
            buildTransitions();

    private final IBusinessStatusQueryRepository businessStatusRepository;

    public StatusTransitionDomainService(IBusinessStatusQueryRepository businessStatusRepository) {
        this.businessStatusRepository = businessStatusRepository;
    }

    public boolean canTransit(BusinessStatusType type, Integer from, Integer to, StatusAction action) {
        if (Objects.isNull(type) || Objects.isNull(from) || Objects.isNull(to) || Objects.isNull(action)) {
            return false;
        }
        if (Objects.equals(from, to)) {
            return true;
        }
        return allowedTargets(type, from, action).contains(to);
    }

    public Set<Integer> allowedTargets(BusinessStatusType type, Integer from, StatusAction action) {
        if (Objects.isNull(type) || Objects.isNull(from) || Objects.isNull(action)) {
            return Collections.emptySet();
        }
        Map<StatusAction, Map<Integer, Set<Integer>>> actions = TRANSITIONS.get(type);
        if (Objects.isNull(actions)) {
            return Collections.emptySet();
        }
        Map<Integer, Set<Integer>> fromTransitions = actions.get(action);
        if (Objects.isNull(fromTransitions)) {
            return Collections.emptySet();
        }
        return fromTransitions.getOrDefault(from, Collections.emptySet());
    }

    public void assertCanTransit(BusinessStatusType type, Integer from, Integer to, StatusAction action) {
        if (canTransit(type, from, to, action)) {
            return;
        }
        throw new ApiException(ErrorCode.STATUS_TRANSITION_ERROR,
                String.format("「%s」不允许变更为「%s」", statusName(type, from), statusName(type, to)));
    }

    /**
     * 需求 / 缺陷是否已开始：需求除待接受、已拒绝外均视为已开始，缺陷除待接受外均视为已开始
     */
    public boolean isWorkItemStarted(BusinessStatusType type, Integer status) {
        if (Objects.isNull(type) || Objects.isNull(status)) {
            return false;
        }
        if (BusinessStatusType.DEMAND == type) {
            return !Objects.equals(status, DEMAND_NOT_HANDLE) && !Objects.equals(status, DEMAND_REFUSED);
        }
        if (BusinessStatusType.BUG == type) {
            return !Objects.equals(status, BUG_NOT_HANDLE);
        }
        return false;
    }

    private String statusName(BusinessStatusType type, Integer value) {
        BusinessStatusBO status = businessStatusRepository.getStatus(type, value);
        if (Objects.nonNull(status) && Objects.nonNull(status.getStatusName())) {
            return status.getStatusName();
        }
        return String.valueOf(value);
    }

    private static Map<BusinessStatusType, Map<StatusAction, Map<Integer, Set<Integer>>>> buildTransitions() {
        Map<BusinessStatusType, Map<StatusAction, Map<Integer, Set<Integer>>>> all = new HashMap<>();

        Map<Integer, Set<Integer>> demandUser = new HashMap<>();
        demandUser.put(DEMAND_NOT_HANDLE, targets(DEMAND_ACCEPTED, DEMAND_REFUSED));
        demandUser.put(DEMAND_ACCEPTED, targets(DEMAND_WORKING));
        demandUser.put(DEMAND_WORKING, targets(DEMAND_WAIT_TEST));
        demandUser.put(DEMAND_PUBLISHED, targets(DEMAND_ACCEPT_FAILED, DEMAND_ACCEPT_PASSED));
        demandUser.put(DEMAND_ACCEPT_FAILED, targets(DEMAND_WORKING));

        Map<Integer, Set<Integer>> demandPush = new HashMap<>();
        demandPush.put(DEMAND_NOT_HANDLE, targets(DEMAND_WORKING));

        Map<Integer, Set<Integer>> demandPublish = new HashMap<>();
        demandPublish.put(DEMAND_NOT_HANDLE, targets(DEMAND_PUBLISHED));
        demandPublish.put(DEMAND_ACCEPTED, targets(DEMAND_PUBLISHED));
        demandPublish.put(DEMAND_WORKING, targets(DEMAND_PUBLISHED));
        demandPublish.put(DEMAND_WAIT_TEST, targets(DEMAND_PUBLISHED));

        Map<StatusAction, Map<Integer, Set<Integer>>> demandActions = new HashMap<>();
        demandActions.put(StatusAction.USER_UPDATE, demandUser);
        demandActions.put(StatusAction.BATCH_UPDATE, demandUser);
        demandActions.put(StatusAction.SYSTEM_PUSH, demandPush);
        demandActions.put(StatusAction.SYSTEM_PUBLISH, demandPublish);
        all.put(BusinessStatusType.DEMAND, Collections.unmodifiableMap(demandActions));

        Map<Integer, Set<Integer>> bugUser = new HashMap<>();
        bugUser.put(BUG_NOT_HANDLE, targets(BUG_WORKING));
        bugUser.put(BUG_WORKING, targets(BUG_TESTING));
        bugUser.put(BUG_TESTING, targets(BUG_REJECT, BUG_PASS));
        bugUser.put(BUG_REJECT, targets(BUG_WORKING));

        Map<Integer, Set<Integer>> bugPush = new HashMap<>();
        bugPush.put(BUG_NOT_HANDLE, targets(BUG_WORKING));

        Map<Integer, Set<Integer>> bugPublish = new HashMap<>();
        bugPublish.put(BUG_NOT_HANDLE, targets(BUG_PUBLISHED));
        bugPublish.put(BUG_WORKING, targets(BUG_PUBLISHED));
        bugPublish.put(BUG_TESTING, targets(BUG_PUBLISHED));
        bugPublish.put(BUG_REJECT, targets(BUG_PUBLISHED));
        bugPublish.put(BUG_PASS, targets(BUG_PUBLISHED));

        Map<StatusAction, Map<Integer, Set<Integer>>> bugActions = new HashMap<>();
        bugActions.put(StatusAction.USER_UPDATE, bugUser);
        bugActions.put(StatusAction.BATCH_UPDATE, bugUser);
        bugActions.put(StatusAction.SYSTEM_PUSH, bugPush);
        bugActions.put(StatusAction.SYSTEM_PUBLISH, bugPublish);
        all.put(BusinessStatusType.BUG, Collections.unmodifiableMap(bugActions));

        Map<Integer, Set<Integer>> iterationUser = new HashMap<>();
        iterationUser.put(ITERATION_NOT_HANDLE, targets(ITERATION_WORKING, ITERATION_CANCELED));
        iterationUser.put(ITERATION_WORKING, targets(ITERATION_COMPLETE, ITERATION_CANCELED));
        Map<Integer, Set<Integer>> iterationAutoStart = new HashMap<>();
        iterationAutoStart.put(ITERATION_NOT_HANDLE, targets(ITERATION_WORKING));
        Map<StatusAction, Map<Integer, Set<Integer>>> iterationActions = new HashMap<>();
        iterationActions.put(StatusAction.USER_UPDATE, iterationUser);
        iterationActions.put(StatusAction.BATCH_UPDATE, iterationUser);
        iterationActions.put(StatusAction.AUTO_START, iterationAutoStart);
        all.put(BusinessStatusType.ITERATION, Collections.unmodifiableMap(iterationActions));

        Map<Integer, Set<Integer>> workUser = new HashMap<>();
        workUser.put(WORK_NOT_HANDLE, targets(WORK_WORKING));
        workUser.put(WORK_WORKING, targets(WORK_COMPLETE, WORK_PAUSE));
        workUser.put(WORK_PAUSE, targets(WORK_WORKING));

        Map<Integer, Set<Integer>> workPublish = new HashMap<>();
        workPublish.put(WORK_NOT_HANDLE, targets(WORK_COMPLETE));
        workPublish.put(WORK_WORKING, targets(WORK_COMPLETE));

        Map<StatusAction, Map<Integer, Set<Integer>>> workActions = new HashMap<>();
        workActions.put(StatusAction.USER_UPDATE, workUser);
        workActions.put(StatusAction.BATCH_UPDATE, workUser);
        workActions.put(StatusAction.SYSTEM_PUBLISH, workPublish);
        all.put(BusinessStatusType.WORK, Collections.unmodifiableMap(workActions));

        return Collections.unmodifiableMap(all);
    }

    private static Set<Integer> targets(Integer... values) {
        return Collections.unmodifiableSet(new HashSet<>(Arrays.asList(values)));
    }
}
