package com.zj.auth.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.zj.contract.interaction.audit.AuditLogQueryRequest;
import com.zj.contract.interaction.audit.AuditLogView;
import com.zj.contract.model.rpc.PageSize;
import com.zj.domain.entity.bo.auth.AuditLogBO;
import com.zj.domain.entity.bo.auth.AuditLogQueryBO;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.repository.auth.IAuditLogQueryRepository;
import com.zj.domain.repository.auth.IUserQueryRepository;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 审计日志查询：操作人按昵称优先规则回填展示名。
 *
 * @author guyuelan
 */
public class AuditQueryServiceTest {

    private IAuditLogQueryRepository auditLogQueryRepository;

    private IUserQueryRepository userRepository;

    private AuditQueryService auditQueryService;

    @BeforeEach
    void setUp() {
        auditLogQueryRepository = mock(IAuditLogQueryRepository.class);
        userRepository = mock(IUserQueryRepository.class);
        auditQueryService = new AuditQueryService(auditLogQueryRepository,
            new AuditProperties(), userRepository);
    }

    @Test
    void queryShouldFillActorDisplayNameByNickName() {
        PageSize<AuditLogBO> page = new PageSize<>();
        page.setTotal(3);
        page.setData(Arrays.asList(auditLog("u-1", "zhangsan"), auditLog("u-2", "lisi"),
            auditLog("u-3", "wangwu")));
        when(auditLogQueryRepository.queryAuditLogs(any(AuditLogQueryBO.class), eq(1), eq(20)))
            .thenReturn(page);
        when(userRepository.getUserByUserList(Arrays.asList("u-1", "u-2", "u-3")))
            .thenReturn(Arrays.asList(user("u-1", "zhangsan", "张三"), user("u-2", "lisi", null)));

        PageSize<AuditLogView> result = auditQueryService.query(new AuditLogQueryRequest(), 1, 20);

        assertEquals("张三", result.getData().get(0).getActorName(), "操作人展示名应优先取昵称");
        assertEquals("lisi", result.getData().get(1).getActorName(), "昵称缺失时回退用户名");
        assertEquals("wangwu", result.getData().get(2).getActorName(), "用户不存在时保留原操作人名称");
    }

    @Test
    void exportShouldFillActorDisplayNameByNickName() {
        when(auditLogQueryRepository.exportAuditLogs(any(AuditLogQueryBO.class), anyInt()))
            .thenReturn(Collections.singletonList(auditLog("u-1", "zhangsan")));
        when(userRepository.getUserByUserList(Collections.singletonList("u-1")))
            .thenReturn(Collections.singletonList(user("u-1", "zhangsan", "张三")));

        List<AuditLogView> views = auditQueryService.export(new AuditLogQueryRequest());

        assertEquals("张三", views.get(0).getActorName(), "导出操作人也应展示昵称");
    }

    private static AuditLogBO auditLog(String actorId, String actorName) {
        AuditLogBO log = new AuditLogBO();
        log.setActorId(actorId);
        log.setActorName(actorName);
        log.setActorType("USER");
        return log;
    }

    private static UserBO user(String userId, String userName, String nickName) {
        UserBO user = new UserBO();
        user.setUserId(userId);
        user.setUserName(userName);
        user.setNickName(nickName);
        return user;
    }
}
