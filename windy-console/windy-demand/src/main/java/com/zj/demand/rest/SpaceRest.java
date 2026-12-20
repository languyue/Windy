package com.zj.demand.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;

import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.demand.entity.SpaceDto;
import com.zj.demand.entity.SpaceMemberDto;
import com.zj.demand.entity.SpaceMemberUnfinishedDto;
import com.zj.demand.service.SpaceService;
import com.zj.domain.entity.bo.demand.SpaceBO;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/v1/devops")
@AuditOperation(category = AuditCategory.WORKITEM, action = "workitem.space", targetType = "SPACE")
public class SpaceRest {

    private final SpaceService spaceService;

    public SpaceRest(SpaceService spaceService) {
        this.spaceService = spaceService;
    }

    @GetMapping("/spaces")
    @RequiresPermission(PermissionPoint.DEMAND_READ)
    public ResponseMeta<List<SpaceBO>> getSpaceList() {
        return new ResponseMeta<>(ErrorCode.SUCCESS, spaceService.getSpaceList());
    }

    @PostMapping("/spaces")
    @RequiresPermission(PermissionPoint.DEMAND_WRITE)
    public ResponseMeta<SpaceBO> createSpace(@Validated(Create.class) @RequestBody SpaceDto spaceDto) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, spaceService.createSpace(spaceDto));
    }

    @PutMapping("/spaces/{spaceId}")
    @RequiresPermission(PermissionPoint.DEMAND_WRITE)
    public ResponseMeta<Boolean> updateSpace(@PathVariable("spaceId") String spaceId,
                                             @Validated(Update.class) @RequestBody SpaceDto spaceDto) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, spaceService.updateSpace(spaceId, spaceDto));
    }

    @DeleteMapping("/spaces/{spaceId}")
    @RequiresPermission(PermissionPoint.DEMAND_WRITE)
    @AuditOperation(category = AuditCategory.WORKITEM, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
    public ResponseMeta<Boolean> deleteSpace(@PathVariable("spaceId") String spaceId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, spaceService.deleteSpace(spaceId));
    }

    @GetMapping("/spaces/{spaceId}")
    @RequiresPermission(PermissionPoint.DEMAND_READ)
    public ResponseMeta<SpaceBO> getSpace(@PathVariable("spaceId") String spaceId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, spaceService.getSpace(spaceId));
    }

    @GetMapping("/spaces/{spaceId}/members")
    @RequiresPermission(PermissionPoint.DEMAND_READ)
    public ResponseMeta<List<SpaceMemberDto>> querySpaceMembers(@PathVariable("spaceId") String spaceId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, spaceService.querySpaceMembers(spaceId));
    }

    @PostMapping("/spaces/{spaceId}/members")
    @RequiresPermission(PermissionPoint.DEMAND_WRITE)
    public ResponseMeta<Boolean> addSpaceMember(@PathVariable("spaceId") String spaceId,
                                                @RequestBody SpaceMemberDto spaceMemberDto) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, spaceService.addSpaceMember(spaceId, spaceMemberDto.getUserId()));
    }

    @GetMapping("/spaces/{spaceId}/members/{userId}/unfinished")
    @RequiresPermission(PermissionPoint.DEMAND_READ)
    public ResponseMeta<SpaceMemberUnfinishedDto> queryMemberUnfinishedWorkItems(
            @PathVariable("spaceId") String spaceId, @PathVariable("userId") String userId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, spaceService.queryMemberUnfinishedWorkItems(spaceId, userId));
    }

    @DeleteMapping("/spaces/{spaceId}/members/{userId}")
    @RequiresPermission(PermissionPoint.DEMAND_WRITE)
    public ResponseMeta<Boolean> deleteSpaceMember(@PathVariable("spaceId") String spaceId,
                                                   @PathVariable("userId") String userId,
                                                   @RequestParam(value = "force", defaultValue = "false") boolean force) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, spaceService.deleteSpaceMember(spaceId, userId, force));
    }
}
