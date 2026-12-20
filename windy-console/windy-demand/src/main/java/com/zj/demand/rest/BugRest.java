package com.zj.demand.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;

import com.zj.common.digest.DigestEvent;
import com.zj.common.digest.Module;
import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.demand.entity.BugDetailDto;
import com.zj.demand.entity.BugDto;
import com.zj.demand.service.BugService;
import com.zj.domain.entity.bo.demand.BugBO;
import com.zj.domain.entity.bo.demand.BusinessStatusBO;
import com.zj.domain.entity.vo.Update;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.validation.groups.Default;
import java.util.List;

@RestController
@RequestMapping("/v1/devops")
@AuditOperation(category = AuditCategory.WORKITEM, action = "workitem.bug", targetType = "BUG")
public class BugRest {
    private final BugService bugService;

    public BugRest(BugService bugService) {
        this.bugService = bugService;
    }

    @PostMapping("/bugs")
    @RequiresPermission(PermissionPoint.DEMAND_WRITE)
    @DigestEvent(module = Module.WORKITEM, event = "workitem.bug.create")
    public ResponseMeta<BugDto> createBug(@Validated @RequestBody BugDto bugDto) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, bugService.createBug(bugDto));
    }

    @PutMapping("/bug")
    @RequiresPermission(PermissionPoint.DEMAND_WRITE)
    @DigestEvent(module = Module.WORKITEM, event = "workitem.bug.update")
    public ResponseMeta<Boolean> updateBug(@Validated({Default.class, Update.class}) @RequestBody BugDto bugDto) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, bugService.updateBug(bugDto));
    }

    @GetMapping("/bugs")
    @RequiresPermission(PermissionPoint.DEMAND_READ)
    public ResponseMeta<PageSize<BugBO>> getBugPage(@RequestParam(value = "page", defaultValue = "1") Integer page,
                                                    @RequestParam(value = "size", defaultValue = "10") Integer size,
                                                    @RequestParam(value = "name", required = false) String name,
                                                    @RequestParam(value = "spaceId", required = false) String spaceId,
                                                    @RequestParam(value = "iterationId", required = false) String iterationId,
                                                    @RequestParam(value = "acceptor", required = false) String acceptor,
                                                    @RequestParam(value = "type", required = false) Integer type,
                                                    @RequestParam(value = "status", required = false) Integer status) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, bugService.getBugPage(page, size, name, status, spaceId,
                iterationId, acceptor, type));
    }

    @GetMapping("/bug/tags")
    @RequiresPermission(PermissionPoint.DEMAND_READ)
    public ResponseMeta<List<BusinessStatusBO>> getBugTags() {
        return new ResponseMeta<>(ErrorCode.SUCCESS, bugService.getBugTags());
    }

    @GetMapping("/bugs/{bugId}")
    @RequiresPermission(PermissionPoint.DEMAND_READ)
    public ResponseMeta<BugDetailDto> getBug(@PathVariable("bugId") String bugId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, bugService.getBug(bugId));
    }

    @GetMapping("/iterations/{iterationId}/bugs")
    @RequiresPermission(PermissionPoint.DEMAND_READ)
    public ResponseMeta<List<BugBO>> getIterationBugs(@PathVariable("iterationId") String iterationId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, bugService.getIterationBugs(iterationId));
    }

    @GetMapping("/bug/statuses")
    @RequiresPermission(PermissionPoint.DEMAND_READ)
    public ResponseMeta<List<BusinessStatusBO>> getBugStatuses() {
        return new ResponseMeta<>(ErrorCode.SUCCESS, bugService.getBugStatuses());
    }

    @DeleteMapping("/bugs/{bugId}")
    @RequiresPermission(PermissionPoint.DEMAND_WRITE)
    @AuditOperation(category = AuditCategory.WORKITEM, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
    public ResponseMeta<Boolean> deleteBug(@PathVariable("bugId") String bugId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, bugService.deleteBug(bugId));
    }

    @GetMapping("/user/bugs")
    @RequiresPermission(PermissionPoint.DEMAND_READ)
    public ResponseMeta<PageSize<BugBO>> getUserRelatedBugs(@RequestParam(value = "page", defaultValue = "1") Integer page,
                                                            @RequestParam(value = "size", defaultValue = "10") Integer size,
                                                            @RequestParam(value = "status", required = false) Integer status,
                                                            @RequestParam(value = "name", required = false) String name) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, bugService.getUserRelatedBugs(page, size, status, name));
    }

}
