package online.longlian.app.service.admin.account;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import online.longlian.app.common.enumeration.MfaSubjectType;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.entity.User;
import online.longlian.app.pojo.vo.admin.AdminUserSecurityVO;
import online.longlian.app.service.auth.TokenBlacklistService;
import online.longlian.app.service.auth.mfa.MfaService;
import online.longlian.app.service.auth.session.SessionService;
import online.longlian.common.enumeration.Status;
import online.longlian.common.enumeration.TokenType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminUserSecurityServiceTest {

    @Mock private UserMapper userMapper;
    @Mock private MfaService mfaService;
    @Mock private SessionService sessionService;
    @Mock private TokenBlacklistService tokenBlacklistService;

    private AdminUserSecurityService service;

    @BeforeEach
    void setUp() {
        service = new AdminUserSecurityService(userMapper, mfaService, sessionService, tokenBlacklistService);
    }

    @Test
    void shouldListUsersWithMfaEnabledFlag() {
        Page<User> page = new Page<>(1, 10);
        page.setTotal(2);
        page.setRecords(List.of(
                User.builder().id(1L).username("alice").nickname("Alice").email("a@example.com")
                        .status(Status.ENABLED).createdAt(LocalDateTime.of(2026, 12, 1, 0, 0)).build(),
                User.builder().id(2L).username("bob").nickname("Bob").email(null)
                        .status(Status.DISABLED).createdAt(LocalDateTime.of(2026, 12, 2, 0, 0)).build()
        ));
        when(userMapper.selectPageForAdminSecurity(any(), eq("a"))).thenReturn(page);
        when(mfaService.findEnabledSubjectIds(MfaSubjectType.USER, List.of(1L, 2L))).thenReturn(Set.of(1L));

        PageResultBO<AdminUserSecurityVO> result = service.listUsers("a", new PageParamsBO(1, 10));
        assertThat(result.getTotal()).isEqualTo(2L);
        assertThat(result.getList()).hasSize(2);
        assertThat(result.getList().get(0).getMfaEnabled()).isTrue();
        assertThat(result.getList().get(1).getMfaEnabled()).isFalse();
    }

    @Test
    void shouldResetUserMfaAndRevokeAllSessions() {
        when(userMapper.selectById(99L)).thenReturn(null);
        assertThatThrownBy(() -> service.resetUserMfa(99L, 1L, "丢失手机"))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.USER_NOT_EXIT.getCode());

        User user = User.builder().id(10L).username("alice").email("a@example.com").build();
        when(userMapper.selectById(10L)).thenReturn(user);

        service.resetUserMfa(10L, 1L, "丢失手机");
        verify(mfaService).resetByAdmin(MfaSubjectType.USER, 10L, 1L, "丢失手机", "a@example.com", "alice");
        verify(sessionService).revokeRefreshSessions(10L);
        verify(tokenBlacklistService).blacklistAllUserTokens(eq(TokenType.User), eq(10L), anyString());
        verify(sessionService).clearUserSessionCache(10L);
    }
}
