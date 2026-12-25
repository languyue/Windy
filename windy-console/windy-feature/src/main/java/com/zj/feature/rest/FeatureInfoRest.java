package com.zj.feature.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditIgnore;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;

import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.domain.entity.bo.feature.FeatureInfoBO;
import com.zj.feature.entity.BatchDeleteDto;
import com.zj.feature.entity.BatchUpdateFeatures;
import com.zj.feature.entity.CopyCaseFeatureDto;
import com.zj.feature.entity.FeatureInfoDto;
import com.zj.feature.entity.FeatureNodeDto;
import com.zj.feature.entity.PasteFeatureDto;
import com.zj.feature.entity.TagFilterDto;
import com.zj.feature.service.FeatureService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.validation.Valid;
import java.util.List;

@RequestMapping("/v1/devops")
@RestController
@AuditOperation(category = AuditCategory.FEATURE, action = "feature.info", targetType = "FEATURE")
public class FeatureInfoRest {

    private final FeatureService featureService;

    public FeatureInfoRest(FeatureService featureService) {
        this.featureService = featureService;
    }

    @GetMapping("/{caseId}/tree/features")
    @RequiresPermission(PermissionPoint.FEATURE_READ)
    public ResponseMeta<List<FeatureNodeDto>> getFeatureTreeList(@PathVariable("caseId") String caseId) {
        return new ResponseMeta(ErrorCode.SUCCESS, featureService.getFeatureTreeList(caseId));
    }

    @GetMapping("/{caseId}/features")
    @RequiresPermission(PermissionPoint.FEATURE_READ)
    public ResponseMeta<List<FeatureInfoBO>> getFeatureList(@PathVariable("caseId") String caseId) {
        return new ResponseMeta(ErrorCode.SUCCESS, featureService.queryFeatureList(caseId));
    }

    @PostMapping("/feature")
    @RequiresPermission(PermissionPoint.FEATURE_WRITE)
    public ResponseMeta<String> createFeature(@Valid @RequestBody FeatureInfoDto featureInfoDTO) {
        return new ResponseMeta(ErrorCode.SUCCESS, featureService.createFeature(featureInfoDTO));
    }

    @PutMapping("/feature")
    @RequiresPermission(PermissionPoint.FEATURE_WRITE)
    public ResponseMeta<String> updateFeature(@RequestBody FeatureInfoDto featureInfoDto) {
        return new ResponseMeta(ErrorCode.SUCCESS, featureService.updateFeatureInfo(featureInfoDto));
    }

    @DeleteMapping("/feature/{featureId}")
    @RequiresPermission(PermissionPoint.FEATURE_WRITE)
    @AuditOperation(category = AuditCategory.FEATURE, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
    public ResponseMeta<Boolean> deleteFeature(@PathVariable("featureId") String featureId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, featureService.deleteByFeatureId(featureId));
    }

    @PutMapping("/batch/features")
    @RequiresPermission(PermissionPoint.FEATURE_WRITE)
    public ResponseMeta<Boolean> batchUpdateFeatures(@RequestBody BatchUpdateFeatures batchUpdateFeatures) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, featureService.batchUpdateFeatures(batchUpdateFeatures));
    }

    @DeleteMapping("/delete/features")
    @RequiresPermission(PermissionPoint.FEATURE_WRITE)
    @AuditOperation(category = AuditCategory.FEATURE, riskLevel = AuditRiskLevel.HIGH)
    public ResponseMeta<Boolean> batchDeleteFeature(@RequestBody BatchDeleteDto batchDeleteDTO) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, featureService.batchDeleteByFeatureId(batchDeleteDTO));
    }

    @GetMapping("/feature/{featureId}")
    @RequiresPermission(PermissionPoint.FEATURE_READ)
    public ResponseMeta<FeatureInfoDto> queryFeature(@PathVariable("featureId") String featureId) {
        return new ResponseMeta<FeatureInfoDto>(ErrorCode.SUCCESS, featureService.getFeatureById(featureId));
    }

    @GetMapping("/case/{caseId}/features")
    @RequiresPermission(PermissionPoint.FEATURE_READ)
    public ResponseMeta<PageSize<FeatureInfoBO>> queryFeatureTask(
            @PathVariable("caseId") String caseId,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "size", defaultValue = "10") int size) {
        return new ResponseMeta(ErrorCode.SUCCESS, featureService.queryFeaturePage(caseId, page, size));
    }

    @PostMapping("/feature/start/{featureId}")
    @RequiresPermission(PermissionPoint.FEATURE_EXECUTE)
    @AuditOperation(category = AuditCategory.FEATURE, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
    public ResponseMeta<String> startFeatureTask(@PathVariable("featureId") String featureId) {
        return new ResponseMeta(ErrorCode.SUCCESS, featureService.executeFeature(featureId));
    }

    @PostMapping("/feature/tag/filter")
    @RequiresPermission(PermissionPoint.FEATURE_READ)
    @AuditIgnore
    public ResponseMeta<List<FeatureNodeDto>> getFeaturesByTag(@Valid @RequestBody TagFilterDto tagFilterDTO) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, featureService.filterFeaturesByTag(tagFilterDTO));
    }

    @PostMapping("/feature/case/copy")
    @RequiresPermission(PermissionPoint.FEATURE_WRITE)
    public ResponseMeta<Boolean> copyCaseFeatures(@Valid @RequestBody CopyCaseFeatureDto copyCaseFeatures) {
        return new ResponseMeta<Boolean>(ErrorCode.SUCCESS, featureService.copyCaseFeatures(copyCaseFeatures));
    }

    @PostMapping("/feature/paste")
    @RequiresPermission(PermissionPoint.FEATURE_WRITE)
    public ResponseMeta<Boolean> pasteFeatures(@Valid @RequestBody PasteFeatureDto copyFeature) {
        return new ResponseMeta<Boolean>(ErrorCode.SUCCESS, featureService.pasteFeatures(copyFeature));
    }
}
