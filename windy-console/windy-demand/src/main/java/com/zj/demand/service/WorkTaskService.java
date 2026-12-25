package com.zj.demand.service;

import com.zj.contract.interaction.auth.IAuthService;
import com.zj.common.id.UniqueIdService;
import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.common.utils.OrikaUtil;
import com.zj.demand.entity.WorkTaskDto;
import com.zj.domain.entity.bo.demand.BusinessStatusBO;
import com.zj.domain.entity.bo.demand.TaskQueryBO;
import com.zj.domain.entity.bo.demand.WorkTaskBO;
import com.zj.domain.entity.enums.BusinessStatusType;
import com.zj.domain.entity.enums.StatusAction;
import com.zj.domain.repository.demand.IBusinessStatusQueryRepository;
import com.zj.domain.repository.demand.IWorkTaskCommandRepository;
import com.zj.domain.service.demand.BusinessStatusDomainService;
import com.zj.domain.service.demand.StatusTransitionDomainService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

@Slf4j
@Service
public class WorkTaskService {

    private final UniqueIdService uniqueIdService;
    private final IWorkTaskCommandRepository workTaskRepository;
    private final IBusinessStatusQueryRepository businessStatusRepository;
    private final IAuthService authService;
    private final BusinessStatusDomainService businessStatusDomainService;
    private final StatusTransitionDomainService statusTransitionDomainService;

    public WorkTaskService(UniqueIdService uniqueIdService, IWorkTaskCommandRepository workTaskRepository,
                           IBusinessStatusQueryRepository businessStatusRepository, IAuthService authService,
                           BusinessStatusDomainService businessStatusDomainService,
                           StatusTransitionDomainService statusTransitionDomainService) {
        this.uniqueIdService = uniqueIdService;
        this.workTaskRepository = workTaskRepository;
        this.businessStatusRepository = businessStatusRepository;
        this.authService = authService;
        this.businessStatusDomainService = businessStatusDomainService;
        this.statusTransitionDomainService = statusTransitionDomainService;
    }

    public WorkTaskBO createWorkTask(WorkTaskDto workTaskDto) {
        WorkTaskBO workTaskBO = OrikaUtil.convert(workTaskDto, WorkTaskBO.class);
        workTaskBO.setTaskId(uniqueIdService.getUniqueId());
        workTaskBO.setCreator(authService.getCurrentUserId());
        boolean result = workTaskRepository.createTask(workTaskBO);
        return result ? workTaskBO : null;
    }

    @Transactional
    public Boolean updateWorkTask(WorkTaskDto workTaskDto) {
        WorkTaskBO workTask = OrikaUtil.convert(workTaskDto, WorkTaskBO.class);
        WorkTaskBO current = workTaskRepository.getWorkTask(workTask.getTaskId());
        if (Objects.isNull(current)) {
            log.info("work task not exist when update taskId={}", workTask.getTaskId());
            throw new ApiException(ErrorCode.WORK_TASK_NOT_EXIST);
        }
        businessStatusDomainService.checkEditable(BusinessStatusType.WORK, current.getStatus());
        if (Objects.nonNull(workTask.getStatus())
                && !Objects.equals(workTask.getStatus(), current.getStatus())) {
            statusTransitionDomainService.assertCanTransit(BusinessStatusType.WORK, current.getStatus(),
                    workTask.getStatus(), StatusAction.USER_UPDATE);
        }
        return workTaskRepository.updateWorkTask(workTask);
    }

    public PageSize<WorkTaskBO> getWorkTaskPage(Integer page, Integer size, String name, Integer status) {
        String userId = authService.getCurrentUserId();
        TaskQueryBO taskQueryBO =
                TaskQueryBO.builder().page(page).size(size).name(name).userId(userId).status(status).build();
        return workTaskRepository.getWorkTaskPage(taskQueryBO);
    }

    public WorkTaskBO getWorkTask(String taskId) {
        return workTaskRepository.getWorkTask(taskId);
    }

    public List<BusinessStatusBO> getWorkTaskStatuses() {
        return businessStatusRepository.getWorkTaskStatuses();
    }

    public Boolean deleteWorkTask(String taskId) {
        return workTaskRepository.deleteWorkTask(taskId);
    }
}
