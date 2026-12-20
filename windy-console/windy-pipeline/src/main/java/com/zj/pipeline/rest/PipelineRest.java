package com.zj.pipeline.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;
import com.zj.common.digest.DigestEvent;
import com.zj.common.digest.Module;
import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.pipeline.PipelineBO;
import com.zj.domain.entity.vo.Create;
import com.zj.domain.entity.vo.Update;
import com.zj.pipeline.entity.dto.PipelineDto;
import com.zj.pipeline.entity.dto.PipelineExecuteDto;
import com.zj.pipeline.entity.dto.PipelineStatusDto;
import com.zj.pipeline.service.PipelineService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * @author guyuelan
 * @since 2021/9/28
 */
@RequestMapping("/v1/devops/pipeline")
@RestController
@AuditOperation(category = AuditCategory.PIPELINE, action = "pipeline.pipeline", targetType = "PIPELINE")
public class PipelineRest {

    private final PipelineService pipelineService;

    public PipelineRest(PipelineService pipelineService) {
        this.pipelineService = pipelineService;
    }

    @ResponseBody
    @GetMapping("/detail/{pipelineId}")
    @RequiresPermission(PermissionPoint.PIPELINE_READ)
    public ResponseMeta<PipelineBO> queryPipeline(@PathVariable("pipelineId") String pipelineId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, pipelineService.getPipelineDetail(pipelineId));
    }

    @ResponseBody
    @PostMapping("")
    @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
    public ResponseMeta<String> createPipeline(@Validated(Create.class) @RequestBody PipelineDto pipelineDto) {
        return new ResponseMeta<String>(ErrorCode.SUCCESS, pipelineService.createPipeline(pipelineDto));
    }

    @ResponseBody
    @PutMapping("/{service}/{pipelineId}")
    @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
    public ResponseMeta<Boolean> updatePipeline(@PathVariable("service") String service,
                                                @PathVariable("pipelineId") String pipelineId,
                                                @Validated(Update.class) @RequestBody PipelineDto pipelineDto) {
        return new ResponseMeta<Boolean>(ErrorCode.SUCCESS, pipelineService.updatePipeline(service, pipelineId,
                pipelineDto));
    }

    @ResponseBody
    @GetMapping("/{serviceId}/list")
    @RequiresPermission(PermissionPoint.PIPELINE_READ)
    public ResponseMeta<List<PipelineBO>> listPipelines(@PathVariable("serviceId") String serviceId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, pipelineService.listPipelines(serviceId));
    }

    @ResponseBody
    @GetMapping("/services/{serviceId}/status")
    @RequiresPermission(PermissionPoint.PIPELINE_READ)
    public ResponseMeta<List<PipelineStatusDto>> getServicePipelineStatus(@PathVariable("serviceId") String serviceId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, pipelineService.getServicePipelineStatus(serviceId));
    }

    @ResponseBody
    @GetMapping("/{pipelineId}/status")
    @RequiresPermission(PermissionPoint.PIPELINE_READ)
    public ResponseMeta<PipelineStatusDto> getPipelineStatus(@PathVariable("pipelineId") String pipelineId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, pipelineService.getPipelineStatus(pipelineId));
    }

    @ResponseBody
    @DeleteMapping("/{service}/{pipelineId}")
    @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
    @AuditOperation(category = AuditCategory.PIPELINE, riskLevel = AuditRiskLevel.HIGH, targetId = "#p1")
    public ResponseMeta<Boolean> deletePipeline(@PathVariable("service") String service,
                                                @PathVariable("pipelineId") String pipelineId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, pipelineService.deletePipeline(service, pipelineId));
    }

    @ResponseBody
    @PostMapping("/{pipelineId}")
    @RequiresPermission(PermissionPoint.PIPELINE_EXECUTE)
    @DigestEvent(module = Module.PIPELINE, event = "pipeline.execute.trigger")
    @AuditOperation(category = AuditCategory.PIPELINE, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
    public ResponseMeta<String> execute(@PathVariable("pipelineId") String pipelineId,
                                        @RequestBody(required = false) PipelineExecuteDto executeDto) {
        return new ResponseMeta<String>(ErrorCode.SUCCESS, pipelineService.execute(pipelineId, executeDto));
    }

    @ResponseBody
    @PutMapping("/{historyId}/pause")
    @RequiresPermission(PermissionPoint.PIPELINE_EXECUTE)
    @AuditOperation(category = AuditCategory.PIPELINE, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
    public ResponseMeta<Boolean> pause(@PathVariable("historyId") String historyId) {
        return new ResponseMeta<Boolean>(ErrorCode.SUCCESS, pipelineService.pause(historyId));
    }
}
