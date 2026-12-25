package com.zj.feature.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;

import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.feature.FeatureHistoryBO;
import com.zj.feature.service.FeatureHistoryService;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RequestMapping("/v1/devops/feature")
@RestController
@AuditOperation(category = AuditCategory.FEATURE, action = "feature.history", targetType = "FEATURE_HISTORY")
public class FeatureHistoryRest {

    private final FeatureHistoryService featureHistoryService;

    public FeatureHistoryRest(FeatureHistoryService featureHistoryService) {
        this.featureHistoryService = featureHistoryService;
    }

    @GetMapping("/{featureId}/histories")
    @RequiresPermission(PermissionPoint.FEATURE_READ)
    public ResponseMeta<List<FeatureHistoryBO>> queryFeatureHistories(@PathVariable("featureId") String featureId) {
        return new ResponseMeta<List<FeatureHistoryBO>>(ErrorCode.SUCCESS, featureHistoryService.featureHistories(featureId));
    }


    @DeleteMapping("/history/{historyId}")
    @RequiresPermission(PermissionPoint.FEATURE_WRITE)
    @AuditOperation(category = AuditCategory.FEATURE, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
    public ResponseMeta<Boolean> deleteFeatureHistory(@PathVariable("historyId") String historyId) {
        return new ResponseMeta<Boolean>(ErrorCode.SUCCESS, featureHistoryService.deleteHistory(historyId));
    }

    @DeleteMapping("/histories")
    @RequiresPermission(PermissionPoint.FEATURE_WRITE)
    @AuditOperation(category = AuditCategory.FEATURE, riskLevel = AuditRiskLevel.HIGH)
    public ResponseMeta<Boolean> batchDeleteFeatureHistories(@RequestBody List<String> historyIds) {
        return new ResponseMeta<Boolean>(ErrorCode.SUCCESS, featureHistoryService.batchDeleteHistories(historyIds));
    }
}
