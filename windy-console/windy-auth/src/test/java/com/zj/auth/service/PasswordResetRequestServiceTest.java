package com.zj.auth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zj.auth.audit.AuditService;
import com.zj.auth.cache.MemoryCacheClient;
import com.zj.contract.interaction.auth.ForgotPasswordRequest;
import com.zj.contract.interaction.auth.ForgotPasswordResult;
import com.zj.contract.interaction.auth.IAuthService;
import com.zj.contract.interaction.auth.PasswordResetRequestView;
import com.zj.contract.interaction.auth.ResetPasswordResult;
import com.zj.contract.interaction.auth.UserDetail;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.PasswordResetRequestBO;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.repository.auth.IPasswordResetRequestRepository;
import com.zj.domain.repository.auth.IUserQueryRepository;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 忘记密码找回申请流：统一响应、限流、办结与取消。
 *
 * @author guyuelan
 */
public class PasswordResetRequestServiceTest {

  private IPasswordResetRequestRepository requestRepository;

  private IUserQueryRepository userRepository;

  private UserService userService;

  private IAuthService authService;

  private PasswordResetRequestService passwordResetRequestService;

  @BeforeEach
  void setUp() {
    requestRepository = mock(IPasswordResetRequestRepository.class);
    userRepository = mock(IUserQueryRepository.class);
    userService = mock(UserService.class);
    authService = mock(IAuthService.class);
    AuditService auditService = mock(AuditService.class);
    when(auditService.serializeDetail(any())).thenReturn("{}");
    when(authService.getCurrentUserId()).thenReturn("admin");
    when(authService.getUserDetail()).thenReturn(UserDetail.builder()
        .userId("admin")
        .userName("admin")
        .nickName("管理员")
        .build());
    passwordResetRequestService = new PasswordResetRequestService(requestRepository,
        userRepository, userService, new MemoryCacheClient(1000), auditService, authService);
  }

  @Test
  void forgotPasswordShouldCreateRequestForExistingUser() {
    UserBO user = user("u1", "windy");
    when(userRepository.getUserByUserName("windy")).thenReturn(user);
    when(requestRepository.findPendingByUserId("u1")).thenReturn(null);

    ForgotPasswordRequest request = new ForgotPasswordRequest();
    request.setUserName(" windy ");
    ForgotPasswordResult result = passwordResetRequestService.forgotPassword(request);

    assertTrue(result.getSubmitted());
    assertTrue(result.getMessage().contains("如账号存在"));
    ArgumentCaptor<PasswordResetRequestBO> captor =
        ArgumentCaptor.forClass(PasswordResetRequestBO.class);
    verify(requestRepository).createRequest(captor.capture());
    PasswordResetRequestBO saved = captor.getValue();
    assertEquals("u1", saved.getUserId());
    assertEquals("windy", saved.getUserName());
    assertEquals(0, saved.getStatus());
    assertNotNull(saved.getRequestId());
  }

  @Test
  void forgotPasswordShouldReturnSameMessageForUnknownUser() {
    when(userRepository.getUserByUserName("ghost")).thenReturn(null);

    ForgotPasswordRequest request = new ForgotPasswordRequest();
    request.setUserName("ghost");
    ForgotPasswordResult result = passwordResetRequestService.forgotPassword(request);

    assertTrue(result.getSubmitted());
    assertTrue(result.getMessage().contains("如账号存在"));
    verify(requestRepository, never()).createRequest(any());
  }

  @Test
  void forgotPasswordShouldRejectTooFrequentSubmissions() {
    when(userRepository.getUserByUserName("windy")).thenReturn(user("u1", "windy"));
    when(requestRepository.findPendingByUserId("u1")).thenReturn(null);
    ForgotPasswordRequest request = new ForgotPasswordRequest();
    request.setUserName("windy");
    passwordResetRequestService.forgotPassword(request);

    ApiException exception = assertThrows(ApiException.class,
        () -> passwordResetRequestService.forgotPassword(request));

    assertEquals(ErrorCode.FORGOT_PASSWORD_TOO_FREQUENT.getCode(), exception.getCode());
  }

  @Test
  void forgotPasswordWithBlankUserNameShouldBeRejected() {
    ForgotPasswordRequest request = new ForgotPasswordRequest();
    request.setUserName(" ");

    ApiException exception = assertThrows(ApiException.class,
        () -> passwordResetRequestService.forgotPassword(request));

    assertEquals(ErrorCode.PARAM_VALIDATE_ERROR.getCode(), exception.getCode());
  }

  @Test
  void listRequestsShouldMapViews() {
    PasswordResetRequestBO request = request("r1", 0);
    request.setHandleBy("admin");
    request.setHandleByName("管理员");
    when(requestRepository.queryRequests(0)).thenReturn(Collections.singletonList(request));

    List<PasswordResetRequestView> views = passwordResetRequestService.listRequests(0);

    assertEquals(1, views.size());
    assertEquals("r1", views.get(0).getRequestId());
    assertEquals("u1", views.get(0).getUserId());
    assertEquals(0, views.get(0).getStatus());
    assertEquals("admin", views.get(0).getHandleBy());
    assertEquals("管理员", views.get(0).getHandleByName());
  }

  @Test
  void completeShouldResetPasswordAndUpdateStatus() {
    PasswordResetRequestBO request = request("r1", 0);
    when(requestRepository.getByRequestId("r1")).thenReturn(request);
    when(userRepository.getUserByUserId("u1")).thenReturn(user("u1", "windy"));
    ResetPasswordResult resetResult = new ResetPasswordResult("TempPass@1234567", 123456L);
    when(userService.resetPassword("u1")).thenReturn(resetResult);

    ResetPasswordResult result = passwordResetRequestService.complete("r1", "已核实身份");

    assertEquals("TempPass@1234567", result.getTemporaryPassword());
    assertEquals(123456L, result.getExpireTime());
    verify(requestRepository).updateRequestStatus(eq("r1"), eq(1), eq("admin"), eq("管理员"),
        eq("已核实身份"), any(Long.class));
  }

  @Test
  void completeHandledOrMissingRequestShouldBeRejected() {
    when(requestRepository.getByRequestId("missing")).thenReturn(null);
    ApiException missing = assertThrows(ApiException.class,
        () -> passwordResetRequestService.complete("missing", null));
    assertEquals(ErrorCode.PASSWORD_RESET_REQUEST_NOT_FIND.getCode(), missing.getCode());

    when(requestRepository.getByRequestId("done")).thenReturn(request("done", 1));
    ApiException handled = assertThrows(ApiException.class,
        () -> passwordResetRequestService.complete("done", null));
    assertEquals(ErrorCode.PASSWORD_RESET_REQUEST_HANDLED.getCode(), handled.getCode());
  }

  @Test
  void cancelShouldUpdateStatusWithoutResettingPassword() {
    when(requestRepository.getByRequestId("r1")).thenReturn(request("r1", 0));

    assertTrue(passwordResetRequestService.cancel("r1", "用户自行找回"));

    verify(requestRepository).updateRequestStatus(eq("r1"), eq(2), eq("admin"), eq("管理员"),
        eq("用户自行找回"), any(Long.class));
    verify(userService, never()).resetPassword(any());
  }

  @Test
  void completeShouldFallbackToUserNameWhenNickNameBlank() {
    when(requestRepository.getByRequestId("r1")).thenReturn(request("r1", 0));
    when(userRepository.getUserByUserId("u1")).thenReturn(user("u1", "windy"));
    when(authService.getUserDetail()).thenReturn(UserDetail.builder()
        .userId("admin")
        .userName("admin")
        .nickName(" ")
        .build());
    when(userService.resetPassword("u1"))
        .thenReturn(new ResetPasswordResult("TempPass@1234567", 123456L));

    passwordResetRequestService.complete("r1", "已核实身份");

    verify(requestRepository).updateRequestStatus(eq("r1"), eq(1), eq("admin"), eq("admin"),
        eq("已核实身份"), any(Long.class));
  }

  @Test
  void pendingRequestShouldPreventDuplicateCreation() {
    when(userRepository.getUserByUserName("windy")).thenReturn(user("u1", "windy"));
    when(requestRepository.findPendingByUserId("u1")).thenReturn(request("r1", 0));
    ForgotPasswordRequest request = new ForgotPasswordRequest();
    request.setUserName("windy");

    ForgotPasswordResult result = passwordResetRequestService.forgotPassword(request);

    assertTrue(result.getSubmitted());
    assertFalse(result.getMessage().isEmpty());
    verify(requestRepository, never()).createRequest(any());
  }

  private static UserBO user(String userId, String userName) {
    UserBO userBO = new UserBO();
    userBO.setUserId(userId);
    userBO.setUserName(userName);
    userBO.setStatus(1);
    return userBO;
  }

  private static PasswordResetRequestBO request(String requestId, int status) {
    PasswordResetRequestBO request = new PasswordResetRequestBO();
    request.setRequestId(requestId);
    request.setUserId("u1");
    request.setUserName("windy");
    request.setStatus(status);
    request.setCreateTime(System.currentTimeMillis());
    return request;
  }
}
