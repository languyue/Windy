package com.zj.demand.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;

import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.demand.entity.IterationDto;
import com.zj.demand.entity.IterationMemberDto;
import com.zj.demand.entity.IterationStatisticDto;
import com.zj.demand.service.IterationService;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.entity.bo.demand.BusinessStatusBO;
import com.zj.domain.entity.bo.demand.IterationBO;
import com.zj.domain.entity.vo.Create;
import com.zj.domain.entity.vo.Update;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/v1/devops")
@AuditOperation(category = AuditCategory.WORKITEM, action = "workitem.iteration", targetType = "ITERATION")
public class IterationRest {
    private final IterationService iterationService;

    public IterationRest(IterationService iterationService) {
        this.iterationService = iterationService;
    }

    @GetMapping("/iterations/{iterationId}/statistic")
    @RequiresPermission(PermissionPoint.DEMAND_READ)
    public ResponseMeta<IterationStatisticDto> getIterationStatistic(@PathVariable("iterationId") String iterationId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, iterationService.getIterationStatistic(iterationId));
    }

    @GetMapping("/{spaceId}/iterations")
    @RequiresPermission(PermissionPoint.DEMAND_READ)
    public ResponseMeta<List<IterationBO>> getSpaceIterationList(@PathVariable("spaceId") String spaceId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, iterationService.getSpaceIterationList(spaceId));
    }

    @PostMapping("/iterations")
    @RequiresPermission(PermissionPoint.DEMAND_WRITE)
    public ResponseMeta<IterationBO> createIteration(@Validated(Create.class) @RequestBody IterationDto iterationDto) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, iterationService.createIteration(iterationDto));
    }

    @PutMapping("/iterations/{iterationId}")
    @RequiresPermission(PermissionPoint.DEMAND_WRITE)
    public ResponseMeta<Boolean> updateIteration(@PathVariable("iterationId") String iterationId,
                                                 @Validated(Update.class) @RequestBody IterationDto iterationDto) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, iterationService.updateIteration(iterationId, iterationDto));
    }

    @DeleteMapping("/iterations/{iterationId}")
    @RequiresPermission(PermissionPoint.DEMAND_WRITE)
    @AuditOperation(category = AuditCategory.WORKITEM, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
    public ResponseMeta<Boolean> deleteIteration(@PathVariable("iterationId") String iterationId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, iterationService.deleteIteration(iterationId));
    }

    @GetMapping("/iterations/{iterationId}")
    @RequiresPermission(PermissionPoint.DEMAND_READ)
    public ResponseMeta<IterationBO> getIteration(@PathVariable("iterationId") String iterationId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, iterationService.getIteration(iterationId));
    }

    @GetMapping("/iterations/{iterationId}/members")
    @RequiresPermission(PermissionPoint.DEMAND_READ)
    public ResponseMeta<List<UserBO>> queryIterationMembers(@PathVariable("iterationId") String iterationId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, iterationService.queryIterationMembers(iterationId));
    }

    @PostMapping("/iterations/{iterationId}/members")
    @RequiresPermission(PermissionPoint.DEMAND_WRITE)
    public ResponseMeta<Boolean> addIterationMember(@RequestBody IterationMemberDto iterationMemberDto) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, iterationService.addIterationMember(iterationMemberDto));
    }

    @DeleteMapping("/iterations/{iterationId}/members/{userId}")
    @RequiresPermission(PermissionPoint.DEMAND_WRITE)
    public ResponseMeta<Boolean> deleteIterationMember(@PathVariable("iterationId") String iterationId,
                                                     @PathVariable("userId") String userId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, iterationService.deleteIterationMember(iterationId, userId));
    }

    @GetMapping("/iteration/statuses")
    @RequiresPermission(PermissionPoint.DEMAND_READ)
    public ResponseMeta<List<BusinessStatusBO>> getIterationStatuses() {
        return new ResponseMeta<>(ErrorCode.SUCCESS, iterationService.getIterationStatuses());
    }
}
