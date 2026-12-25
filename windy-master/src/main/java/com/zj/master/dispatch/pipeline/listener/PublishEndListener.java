package com.zj.master.dispatch.pipeline.listener;

import com.zj.contract.rpc.IConsoleInvoker;
import com.zj.contract.event.PipelineFinishedEvent;
import com.zj.domain.entity.bo.pipeline.PipelineBO;
import com.zj.domain.entity.bo.pipeline.PipelineHistoryBO;
import com.zj.domain.entity.enums.PipelineType;
import com.zj.domain.repository.pipeline.IPipelineHistoryQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineQueryRepository;
import org.apache.commons.lang.StringUtils;
import com.zj.master.entity.vo.NodeStatusChange;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * 发布流水线结束后向 console 宣告事件。
 *
 * 需求、缺陷、工作项、代码变更、发布绑定都属于业务域，它们的后续状态变化是 console 的业务规则，
 * master 只负责报告"这条发布流水线成功了"，不再跨进程写别人的表。
 *
 * @author guyuelan
 * @since 2023/6/29
 */
@Slf4j
@Component
public class PublishEndListener implements IPipelineEndListener {

    private final IPipelineQueryRepository pipelineRepository;
    private final IPipelineHistoryQueryRepository historyRepository;
    private final IConsoleInvoker consoleInvoker;

    public PublishEndListener(IPipelineQueryRepository pipelineRepository,
            IPipelineHistoryQueryRepository historyRepository, IConsoleInvoker consoleInvoker) {
        this.pipelineRepository = pipelineRepository;
        this.historyRepository = historyRepository;
        this.consoleInvoker = consoleInvoker;
    }

    @Override
    public void handleEnd(NodeStatusChange statusChange) {
        PipelineBO pipeline = pipelineRepository.getPipeline(statusChange.getPipelineId());
        if (Objects.isNull(pipeline)) {
            return;
        }

        log.info("pipeline info pipelineId={} pipelineName={} pipelineType={}", pipeline.getPipelineId(),
                pipeline.getPipelineName(), pipeline.getPipelineType());
        boolean isPublish = Objects.equals(pipeline.getPipelineType(), PipelineType.PUBLISH.getType());
        boolean isProdStage = Objects.equals(pipeline.getStage(), PipelineBO.STAGE_PROD);
        if ((!isPublish && !isProdStage) || !statusChange.getProcessStatus().isSuccess()) {
            return;
        }

        String serviceId = pipeline.getServiceId();
        if (StringUtils.isBlank(serviceId) && isProdStage) {
            PipelineHistoryBO history = historyRepository.getPipelineHistory(statusChange.getHistoryId());
            serviceId = Objects.nonNull(history) ? history.getServiceId() : null;
        }
        PipelineFinishedEvent event = new PipelineFinishedEvent();
        event.setPipelineId(pipeline.getPipelineId());
        event.setHistoryId(statusChange.getHistoryId());
        event.setServiceId(serviceId);
        event.setPipelineType(pipeline.getPipelineType());
        event.setProcessStatus(statusChange.getProcessStatus().getType());
        boolean delivered = consoleInvoker.notifyPipelineFinished(event);
        log.info("pipeline finished event pipelineId={} prodStage={} delivered={}",
                pipeline.getPipelineId(), isProdStage, delivered);
    }
}
