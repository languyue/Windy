package com.zj.auth.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditEvent;
import com.zj.common.audit.AuditOutcome;
import com.zj.common.audit.AuditRiskLevel;
import com.zj.domain.entity.bo.auth.AuditLogBO;
import com.zj.domain.repository.auth.IAuditLogCommandRepository;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 审计写入与详情脱敏。
 *
 * @author guyuelan
 */
public class AuditServiceTest {

  private IAuditLogCommandRepository auditLogRepository;

  private AuditProperties auditProperties;

  private AuditService auditService;

  @BeforeEach
  void setUp() {
    auditLogRepository = mock(IAuditLogCommandRepository.class);
    auditProperties = new AuditProperties();
    auditService = new AuditService(auditLogRepository, new ObjectMapper(), auditProperties);
  }

  @Test
  void recordShouldFillMetadataAndPersist() {
    AuditEvent event = new AuditEvent()
        .setCategory(AuditCategory.ADMIN)
        .setAction("user.create")
        .setOutcome(AuditOutcome.SUCCESS)
        .setRiskLevel(AuditRiskLevel.MEDIUM)
        .setActorId("u1")
        .setActorName("windy")
        .setTargetType("USER")
        .setTargetId("u2")
        .setTargetName("target");

    auditService.record(event);

    ArgumentCaptor<AuditLogBO> captor = ArgumentCaptor.forClass(AuditLogBO.class);
    verify(auditLogRepository).createAuditLog(captor.capture());
    AuditLogBO bo = captor.getValue();
    assertNotNull(bo.getEventId());
    assertEquals("ADMIN", bo.getCategory());
    assertEquals("user.create", bo.getAction());
    assertEquals("SUCCESS", bo.getOutcome());
    assertEquals("MEDIUM", bo.getRiskLevel());
    assertEquals("u1", bo.getActorId());
    assertEquals("windy", bo.getActorName());
    assertEquals("USER", bo.getActorType());
    assertEquals("u2", bo.getTargetId());
    assertTrue(bo.getCreateTime() > 0);
  }

  @Test
  void sensitiveFieldsShouldBeMaskedRecursively() {
    Map<String, Object> nested = new LinkedHashMap<>();
    nested.put("accessToken", "token-value");
    nested.put("clientSecret", "secret-value");
    Map<String, Object> item = new LinkedHashMap<>();
    item.put("ticket", "ticket-value");
    item.put("safe", "keep-me");
    Map<String, Object> detail = new LinkedHashMap<>();
    detail.put("userName", "windy");
    detail.put("password", "p@ssw0rd");
    detail.put("newPassword", "n3w");
    detail.put("authorization", "Bearer abc");
    detail.put("apiKey", "key-value");
    detail.put("privateKey", "private-key-value");
    detail.put("nested", nested);
    detail.put("items", Collections.singletonList(item));
    detail.put("list", Arrays.asList(Collections.singletonMap("pwd", "list-pwd")));

    String serialized = auditService.serializeDetail(detail);

    assertNotNull(serialized);
    assertFalse(serialized.contains("p@ssw0rd"));
    assertFalse(serialized.contains("n3w"));
    assertFalse(serialized.contains("Bearer abc"));
    assertFalse(serialized.contains("key-value"));
    assertFalse(serialized.contains("private-key-value"));
    assertFalse(serialized.contains("token-value"));
    assertFalse(serialized.contains("secret-value"));
    assertFalse(serialized.contains("ticket-value"));
    assertFalse(serialized.contains("list-pwd"));
    assertTrue(serialized.contains("windy"));
    assertTrue(serialized.contains("keep-me"));
    assertTrue(serialized.contains("******"));
  }

  @Test
  void detailShouldBeTruncatedToMaxLength() {
    char[] chars = new char[6000];
    Arrays.fill(chars, 'a');
    Map<String, Object> detail = new LinkedHashMap<>();
    detail.put("payload", new String(chars));

    String serialized = auditService.serializeDetail(detail);

    assertNotNull(serialized);
    assertEquals(4000, serialized.length());
  }

  @Test
  void nullDetailShouldSerializeToNull() {
    assertNull(auditService.serializeDetail(null));
  }

  @Test
  void recordShouldBeSkippedWhenDisabled() {
    auditProperties.setEnabled(false);

    auditService.record(new AuditEvent().setAction("user.create"));

    verify(auditLogRepository, never()).createAuditLog(any());
  }

  @Test
  void recordShouldSwallowRepositoryFailure() {
    doThrow(new RuntimeException("db down")).when(auditLogRepository).createAuditLog(any());

    auditService.record(new AuditEvent().setAction("user.create"));

    verify(auditLogRepository).createAuditLog(any());
  }
}
