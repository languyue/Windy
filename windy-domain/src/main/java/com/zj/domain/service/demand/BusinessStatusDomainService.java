package com.zj.domain.service.demand;

import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.demand.BusinessStatusBO;
import com.zj.domain.entity.enums.BusinessStatusType;
import com.zj.domain.entity.enums.WorkItemType;
import com.zj.domain.repository.demand.IBusinessStatusQueryRepository;

import java.util.Objects;

/**
 * 业务状态领域服务：维护状态字典中的不可变更（终态）规则。
 *
 * <p>业务状态字典中 operate_type >= 2 均视为终态（2 为已验收/已发布/已完成等，3 为需求已拒绝/迭代已取消）；
 * 进入终态后整条记录不允许修改，该不变量由领域层统一约束。</p>
 *
 * @author guyuelan
 */
public class BusinessStatusDomainService {

    private final IBusinessStatusQueryRepository businessStatusRepository;

    public BusinessStatusDomainService(IBusinessStatusQueryRepository businessStatusRepository) {
        this.businessStatusRepository = businessStatusRepository;
    }

    /**
     * 指定业务状态是否处于不可变更终态
     */
    public boolean isUnchangeable(BusinessStatusType type, Integer status) {
        BusinessStatusBO businessStatus = businessStatusRepository.getStatus(type, status);
        return Objects.nonNull(businessStatus) && businessStatus.isUnchangeable();
    }

    public boolean isUnchangeable(WorkItemType type, Integer status) {
        return isUnchangeable(type.getStatusType(), status);
    }

    /**
     * 终态整条不可修改：按业务类型抛出对应异常，未进入终态时放行
     */
    public void checkEditable(BusinessStatusType type, Integer status) {
        if (!isUnchangeable(type, status)) {
            return;
        }
        switch (type) {
            case DEMAND:
                throw new ApiException(ErrorCode.DEMAND_IS_UNCHANGEABLE);
            case BUG:
                throw new ApiException(ErrorCode.BUG_IS_UNCHANGEABLE);
            case ITERATION:
                throw new ApiException(ErrorCode.ITERATION_UPDATE_UNCHANGEABLE);
            case WORK:
                throw new ApiException(ErrorCode.WORK_TASK_IS_UNCHANGEABLE);
            default:
                throw new ApiException(ErrorCode.STATUS_UNCHANGEABLE_ERROR);
        }
    }

    /**
     * 需求 / 缺陷终态不可更新：未完结时放行，终态时按类型抛出对应业务异常
     */
    public void checkWorkItemUpdatable(WorkItemType type, Integer status) {
        checkEditable(type.getStatusType(), status);
    }
}
