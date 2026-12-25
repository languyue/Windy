package com.zj.master.notify.event;

import com.zj.contract.event.TaskExecutionNotifyEvent;
import com.zj.contract.event.payload.GenerateRecordPayload;
import com.zj.contract.model.generate.GenerateDetail;
import com.zj.contract.support.enums.NotifyType;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.domain.entity.bo.log.DispatchLogBO;
import com.zj.domain.entity.bo.service.GenerateRecordBO;
import com.zj.domain.repository.log.IDispatchLogCommandRepository;
import com.zj.domain.repository.service.IGenerateRecordCommandRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 二方包生成记录回写回归：
 *
 * <ul>
 *   <li>旧客户端只在 generateParams 带版本时也能落库</li>
 *   <li>同一记录重复通知幂等，失败版本用新 recordId 重试要替换旧记录</li>
 *   <li>终态更新要同步收尾调度日志，且日志回写失败不能影响记录更新结果</li>
 * </ul>
 *
 * @author guyuelan
 */
public class GenerateRecordEventTest {

  private StubGenerateRecordRepository recordRepository;
  private StubDispatchLogRepository dispatchLogRepository;
  private CreateGenerateRecordEvent createEvent;
  private UpdateGenerateRecordEvent updateEvent;

  @BeforeEach
  void setUp() {
    recordRepository = new StubGenerateRecordRepository();
    dispatchLogRepository = new StubDispatchLogRepository();
    createEvent = new CreateGenerateRecordEvent(recordRepository, dispatchLogRepository);
    updateEvent = new UpdateGenerateRecordEvent(recordRepository, dispatchLogRepository);
  }

  @Test
  void createShouldFallBackToGenerateDetailVersionAndLinkLog() {
    GenerateRecordPayload payload = payload("r1", null, "s1", "1.0.0");

    assertTrue(createEvent.handle(createEvent(payload, "log-1")));

    assertEquals(1, recordRepository.records.size());
    assertEquals("1.0.0", recordRepository.records.get(0).getVersion());
    assertEquals("log-1", dispatchLogRepository.sourceLogId);
    assertEquals("r1", dispatchLogRepository.sourceRecordId);
  }

  @Test
  void duplicateCreateShouldBeIdempotent() {
    recordRepository.records.add(record("r1", "s1", "1.0.0", ProcessStatus.RUNNING));

    assertTrue(createEvent.handle(createEvent(payload("r1", "1.0.0", "s1", "1.0.0"), "log-1")));

    assertEquals(1, recordRepository.records.size(), "重复通知不能重复插入");
    assertTrue(recordRepository.deletedIds.isEmpty(), "同一条记录不能删除");
  }

  @Test
  void failedVersionRetryShouldReplaceOldRecord() {
    recordRepository.records.add(record("old", "s1", "1.0.0", ProcessStatus.FAIL));

    assertTrue(createEvent.handle(createEvent(payload("new", "1.0.0", "s1", "1.0.0"), "log-1")));

    assertEquals(Collections.singletonList("old"), recordRepository.deletedIds);
    assertEquals(1, recordRepository.records.size());
    assertEquals("new", recordRepository.records.get(0).getRecordId());
  }

  @Test
  void createWithoutVersionShouldReturnFalse() {
    assertFalse(createEvent.handle(createEvent(payload("r1", null, "s1", null), "log-1")));
    assertTrue(recordRepository.records.isEmpty());
  }

  @Test
  void completeUpdateShouldFinishDispatchLog() {
    recordRepository.records.add(record("r1", "s1", "1.0.0", ProcessStatus.RUNNING));

    assertTrue(updateEvent.handle(updateEvent(ProcessStatus.SUCCESS, "log-1")));

    assertEquals(ProcessStatus.SUCCESS.getType(), recordRepository.records.get(0).getStatus());
    assertEquals("log-1", dispatchLogRepository.statusLogId);
    assertEquals(Integer.valueOf(ProcessStatus.SUCCESS.getType()), dispatchLogRepository.status);
  }

  @Test
  void runningUpdateShouldNotTouchDispatchLog() {
    recordRepository.records.add(record("r1", "s1", "1.0.0", ProcessStatus.RUNNING));

    assertTrue(updateEvent.handle(updateEvent(ProcessStatus.RUNNING, "log-1")));

    assertNull(dispatchLogRepository.statusLogId);
  }

  @Test
  void missingRecordShouldReturnFalseAndKeepDispatchLog() {
    assertFalse(updateEvent.handle(updateEvent(ProcessStatus.SUCCESS, "log-1")));
    assertNull(dispatchLogRepository.statusLogId);
  }

  @Test
  void dispatchLogFailureShouldNotFailRecordUpdate() {
    recordRepository.records.add(record("r1", "s1", "1.0.0", ProcessStatus.RUNNING));
    dispatchLogRepository.throwOnUpdate = true;

    assertTrue(updateEvent.handle(updateEvent(ProcessStatus.SUCCESS, "log-1")));
    assertEquals(ProcessStatus.SUCCESS.getType(), recordRepository.records.get(0).getStatus());
  }

  private TaskExecutionNotifyEvent createEvent(GenerateRecordPayload payload, String logId) {
    return new TaskExecutionNotifyEvent().executeId(payload.getRecordId()).logId(logId)
        .notifyType(NotifyType.CREATE_GENERATE_MAVEN).status(ProcessStatus.RUNNING).params(payload);
  }

  private TaskExecutionNotifyEvent updateEvent(ProcessStatus status, String logId) {
    GenerateRecordPayload payload = new GenerateRecordPayload();
    payload.setRecordId("r1");
    payload.setGenerateResult(Collections.singletonList("done"));
    return new TaskExecutionNotifyEvent().executeId("r1").logId(logId)
        .notifyType(NotifyType.UPDATE_GENERATE_MAVEN).status(status).params(payload);
  }

  private GenerateRecordPayload payload(String recordId, String version, String serviceId,
      String detailVersion) {
    GenerateRecordPayload payload = new GenerateRecordPayload();
    payload.setRecordId(recordId);
    payload.setVersion(version);
    payload.setServiceId(serviceId);
    payload.setStatus(ProcessStatus.RUNNING.getType());
    GenerateDetail detail = new GenerateDetail();
    detail.setVersion(detailVersion);
    payload.setGenerateParams(detail);
    return payload;
  }

  private GenerateRecordBO record(String recordId, String serviceId, String version,
      ProcessStatus status) {
    GenerateRecordBO record = new GenerateRecordBO();
    record.setRecordId(recordId);
    record.setServiceId(serviceId);
    record.setVersion(version);
    record.setStatus(status.getType());
    return record;
  }

  private static class StubGenerateRecordRepository implements IGenerateRecordCommandRepository {

    private final List<GenerateRecordBO> records = new ArrayList<>();
    private final List<String> deletedIds = new ArrayList<>();

    @Override
    public boolean create(GenerateRecordBO generateRecordBO) {
      records.add(generateRecordBO);
      return true;
    }

    @Override
    public boolean update(GenerateRecordBO generateRecordBO) {
      GenerateRecordBO target = records.stream()
          .filter(record -> Objects.equals(record.getRecordId(), generateRecordBO.getRecordId()))
          .findFirst().orElse(null);
      if (Objects.isNull(target)) {
        return false;
      }
      target.setStatus(generateRecordBO.getStatus());
      target.setGenerateResult(generateRecordBO.getGenerateResult());
      return true;
    }

    @Override
    public boolean delete(String recordId) {
      deletedIds.add(recordId);
      return records.removeIf(record -> Objects.equals(record.getRecordId(), recordId));
    }

    @Override
    public List<GenerateRecordBO> getServiceRecords(String serviceId) {
      return records.stream().filter(record -> Objects.equals(record.getServiceId(), serviceId))
          .collect(Collectors.toList());
    }

    @Override
    public List<GenerateRecordBO> getGenerateRecord(String serviceId, String version) {
      return records.stream()
          .filter(record -> Objects.equals(record.getServiceId(), serviceId)
              && Objects.equals(record.getVersion(), version))
          .collect(Collectors.toList());
    }
  }

  private static class StubDispatchLogRepository implements IDispatchLogCommandRepository {

    private String statusLogId;
    private Integer status;
    private String sourceLogId;
    private String sourceRecordId;
    private boolean throwOnUpdate;

    @Override
    public List<String> delete7DayLog() {
      return Collections.emptyList();
    }

    @Override
    public void saveLog(DispatchLogBO taskLog) {
    }

    @Override
    public boolean updateLogStatus(String logId, int type) {
      if (throwOnUpdate) {
        throw new IllegalStateException("db error");
      }
      this.statusLogId = logId;
      this.status = type;
      return true;
    }

    @Override
    public boolean updateLogMasterIp(String logId, String localIP, Integer lockVersion) {
      return true;
    }

    @Override
    public boolean updateLogSourceRecord(String logId, String recordId) {
      this.sourceLogId = logId;
      this.sourceRecordId = recordId;
      return true;
    }

    @Override
    public List<DispatchLogBO> getRunningDispatchLog() {
      return Collections.emptyList();
    }

    @Override
    public DispatchLogBO getDispatchLog(String logId) {
      return null;
    }

    @Override
    public DispatchLogBO getDispatchLogBySourceRecordId(String sourceRecordId) {
      return null;
    }
  }
}
