package com.mt.framework.log;

import com.mt.framework.spi.AuditSink;
import com.mt.framework.spi.OperLogRecord;
import com.mt.framework.tenant.TenantContext;
import com.mt.framework.tenant.TenantInfo;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Method;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link OperLogAspect} 成功/失败留痕、status、脱敏入参。
 *
 * @author shang
 */
@ExtendWith(MockitoExtension.class)
class OperLogAspectTest {

    @Mock
    private AuditSink auditSink;

    @Mock
    private ProceedingJoinPoint joinPoint;

    @Mock
    private MethodSignature methodSignature;

    private OperLogAspect aspect;

    private OperLog operLogAnnotation;

    @BeforeEach
    void setUp() throws NoSuchMethodException {
        aspect = new OperLogAspect(auditSink);
        Method m = OperLogAspectTest.class.getDeclaredMethod("sampleOperLogMethod");
        operLogAnnotation = m.getAnnotation(OperLog.class);
        when(joinPoint.getSignature()).thenReturn(methodSignature);
        when(methodSignature.getDeclaringTypeName()).thenReturn(OperLogAspectTest.class.getName());
        when(methodSignature.getName()).thenReturn("sampleOperLogMethod");
        TenantContext.set(TenantInfo.builder()
                .currentTenantId(1L)
                .userId(10L)
                .username("u1")
                .build());
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @OperLog(title = "用户管理", businessType = BusinessType.INSERT)
    void sampleOperLogMethod() {
        // 仅用于读取 @OperLog 注解
    }

    @Test
    @DisplayName("成功：status=0，oper_param 脱敏")
    void successLog() throws Throwable {
        when(joinPoint.proceed()).thenReturn(Map.of("userId", 1L));
        when(joinPoint.getArgs()).thenReturn(new Object[]{Map.of("username", "u1", "password", "secret123")});

        Object out = aspect.around(joinPoint, operLogAnnotation);
        assertThat(out).isInstanceOf(Map.class);
        @SuppressWarnings("unchecked")
        Map<String, Object> map = (Map<String, Object>) out;
        assertThat(map.get("userId")).isEqualTo(1L);

        ArgumentCaptor<OperLogRecord> captor = ArgumentCaptor.forClass(OperLogRecord.class);
        verify(auditSink).saveOperLogAsync(captor.capture());
        OperLogRecord record = captor.getValue();
        assertThat(record.status()).isEqualTo("0");
        assertThat(record.errorMsg()).isNull();
        assertThat(record.operParam()).contains("***");
        assertThat(record.operParam()).doesNotContain("secret123");
        assertThat(record.operParam().length()).isLessThanOrEqualTo(SensitiveMasker.MAX_LENGTH);
    }

    @Test
    @DisplayName("失败：status=1，error_msg 有内容")
    void failureLog() throws Throwable {
        when(joinPoint.proceed()).thenThrow(new IllegalStateException("boom"));
        when(joinPoint.getArgs()).thenReturn(new Object[]{});

        assertThatThrownBy(() -> aspect.around(joinPoint, operLogAnnotation))
                .isInstanceOf(IllegalStateException.class);

        ArgumentCaptor<OperLogRecord> captor = ArgumentCaptor.forClass(OperLogRecord.class);
        verify(auditSink).saveOperLogAsync(captor.capture());
        OperLogRecord record = captor.getValue();
        assertThat(record.status()).isEqualTo("1");
        assertThat(record.errorMsg()).contains("IllegalStateException");
    }
}