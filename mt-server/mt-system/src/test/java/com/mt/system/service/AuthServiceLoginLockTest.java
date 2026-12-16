package com.mt.system.service;

import com.mt.framework.core.BizException;
import com.mt.framework.core.ErrorCode;
import com.mt.framework.security.AuthProperties;
import com.mt.framework.security.CaptchaService;
import com.mt.framework.security.LoginFailGuard;
import com.mt.framework.security.SessionService;
import com.mt.framework.security.TenantRuntimeConfig;
import com.mt.framework.spi.AuditSink;
import com.mt.framework.spi.LoginAccount;
import com.mt.framework.spi.UserAccountProvider;
import com.mt.system.dto.LoginReq;
import com.mt.system.mapper.SysUserMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 登录锁定与未知租户不计数。
 *
 * @author shang
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceLoginLockTest {

    @Mock
    private UserAccountProvider userAccountProvider;
    @Mock
    private CaptchaService captchaService;
    @Mock
    private LoginFailGuard loginFailGuard;
    @Mock
    private SessionService sessionService;
    @Mock
    private TenantRuntimeConfig tenantRuntimeConfig;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private SysUserMapper userMapper;
    @Mock
    private AuthProperties authProperties;
    @Mock
    private AuditSink auditSink;

    @InjectMocks
    private AuthService authService;

    @Test
    @DisplayName("未知租户：A0233 且不调用 onFailure")
    void unknownTenantDoesNotCountFailure() {
        when(authProperties.isCaptchaEnabled()).thenReturn(false);
        when(userAccountProvider.loadForLogin("bad_tenant", "u1"))
                .thenReturn(LoginAccount.tenantNotFound("bad_tenant"));

        LoginReq req = loginReq("bad_tenant", "u1", "pwd12345");
        assertThatThrownBy(() -> authService.login(req, "127.0.0.1", "JUnit"))
                .isInstanceOf(BizException.class)
                .satisfies(ex -> assertThat(((BizException) ex).getErrorCode()).isEqualTo(ErrorCode.BAD_CREDENTIALS));

        verify(loginFailGuard, never()).onFailure(anyLong(), anyString(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("已锁定：直接 A0235，不校验密码")
    void lockedAccountThrows423() {
        when(userAccountProvider.loadForLogin("tena", "u1")).thenReturn(sampleAccount());
        when(tenantRuntimeConfig.captchaEnabled(1L)).thenReturn(false);
        when(loginFailGuard.lockedRemainMinutes(1L, "u1")).thenReturn(8L);

        LoginReq req = loginReq("tena", "u1", "pwd12345");
        assertThatThrownBy(() -> authService.login(req, "127.0.0.1", "JUnit"))
                .isInstanceOf(BizException.class)
                .satisfies(ex -> assertThat(((BizException) ex).getErrorCode()).isEqualTo(ErrorCode.ACCOUNT_LOCKED));

        verify(passwordEncoder, never()).matches(anyString(), anyString());
        verify(loginFailGuard, never()).onFailure(anyLong(), anyString(), anyInt(), anyInt());
    }

    private static LoginAccount sampleAccount() {
        return new LoginAccount(
                true, 1L, "tena", "租户1", "0",
                true, 100L, "u1", "用户", "$2a$hash", "0",
                null, null, null);
    }

    private static LoginReq loginReq(String tenantCode, String username, String password) {
        LoginReq req = new LoginReq();
        req.setTenantCode(tenantCode);
        req.setUsername(username);
        req.setPassword(password);
        return req;
    }
}