package com.mt.framework.web;

import com.mt.framework.core.BizException;
import com.mt.framework.core.ErrorCode;
import com.mt.framework.core.R;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.List;

/**
 * 全局异常处理。
 * <p>
 * 关键约束：
 * <ul>
 * <li>鉴权异常保留 {@link ErrorCode} 自带 HTTP 状态，<b>不被兜底成 500</b>；</li>
 * <li>参数校验统一 {@code A0200}，msg 只拼接<b>首个</b>字段错误；</li>
 * <li>唯一约束冲突转 {@code A0201}，响应体不含任何 SQL/堆栈。</li>
 * </ul>
 *
 * @author shang
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    private ResponseEntity<R<Void>> build(ErrorCode code, String msg) {
        return ResponseEntity.status(HttpStatus.valueOf(code.getHttpStatus())).body(R.fail(code, msg));
    }

    /** 1. 业务/鉴权异常（AuthException 是 BizException 子类，一并命中） */
    @ExceptionHandler(BizException.class)
    public ResponseEntity<R<Void>> handleBiz(BizException e) {
        ErrorCode code = e.getErrorCode();
        if (code.getHttpStatus() >= 500) {
            // 5xx：对外固定文案，细节只进日志（F-58 规则 2，避免泄漏内部信息）
            log.error("业务异常（{}）：{}", code.getCode(), e.getMessage(), e);
            return build(code, code.message());
        }
        log.warn("业务异常（{}）：{}", code.getCode(), e.getMessage());
        return build(code, e.getMessage());
    }

    /** 2. @Valid 请求体校验失败 */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<R<Void>> handleMethodArgumentNotValid(MethodArgumentNotValidException e) {
        return build(ErrorCode.PARAM_INVALID, firstFieldMessage(e.getBindingResult().getFieldErrors()));
    }

    /** 3. 表单/Query 绑定失败 */
    @ExceptionHandler(BindException.class)
    public ResponseEntity<R<Void>> handleBind(BindException e) {
        return build(ErrorCode.PARAM_INVALID, firstFieldMessage(e.getBindingResult().getFieldErrors()));
    }

    /** 4. 方法参数约束校验失败 */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<R<Void>> handleConstraintViolation(ConstraintViolationException e) {
        String detail = e.getConstraintViolations() == null ? null : e.getConstraintViolations().stream()
                .findFirst()
                .map(ConstraintViolation::getMessage)
                .orElse(null);
        return build(ErrorCode.PARAM_INVALID, ErrorCode.PARAM_INVALID.message(
                detail == null ? "参数不合法" : detail));
    }

    /** 5. 缺参 / 类型不匹配 / 请求体不可读 */
    @ExceptionHandler({MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class,
            HttpMessageNotReadableException.class})
    public ResponseEntity<R<Void>> handleBadRequest(Exception e) {
        String detail = e instanceof MissingServletRequestParameterException missing
                ? "缺少必填参数 " + missing.getParameterName()
                : "请求参数格式不正确";
        return build(ErrorCode.PARAM_INVALID, ErrorCode.PARAM_INVALID.message(detail));
    }

    /** 6. 请求方法不支持 */
    /**
     * 未知路径 / 未实现的端点 → <b>404 A0203</b>（不是 500）。
     * <p>
     * 为什么必须单独处理：Spring Boot 3.2+ 对"找不到静态资源"抛
     * {@code NoResourceFoundException}，若不拦截会落到 {@code Throwable} 分支变成
     * {@code 500 A0100}。后果有两个：
     * <ol>
     *   <li>**掩盖"端点漏实现"**——BUG-001（A7/A8 未实现）当时就表现为 500，排查方向被带偏；</li>
     *   <li>运维把 {@code springdoc.api-docs.enabled=false} 关掉文档后，探测 {@code /v3/api-docs}
     *       得到 500 而不是预期的 404，会让探活/网关规则误判为"服务异常"。</li>
     * </ol>
     */
    @ExceptionHandler({org.springframework.web.servlet.resource.NoResourceFoundException.class,
            org.springframework.web.servlet.NoHandlerFoundException.class})
    public ResponseEntity<R<Void>> handleNotFound(Exception e) {
        log.debug("未知路径（按 404 处理）：{}", e.getMessage());
        ErrorCode code = ErrorCode.NOT_FOUND;
        return ResponseEntity.status(code.getHttpStatus()).body(R.fail(code));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<R<Void>> handleMethodNotSupported(HttpRequestMethodNotSupportedException e) {
        return build(ErrorCode.PARAM_INVALID, ErrorCode.PARAM_INVALID.message("请求方法不支持：" + e.getMethod()));
    }

    /** 7. 唯一约束冲突（G-10 幂等兜底） */
    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<R<Void>> handleDuplicateKey(DuplicateKeyException e) {
        log.warn("唯一约束冲突：{}", e.getMostSpecificCause().getMessage());
        return build(ErrorCode.DUPLICATE_KEY, ErrorCode.DUPLICATE_KEY.message());
    }

    /** 8. 依赖不可用（Redis / 数据库连接） */
    @ExceptionHandler({DataAccessResourceFailureException.class, RedisConnectionFailureException.class})
    public ResponseEntity<R<Void>> handleDependencyUnavailable(Exception e) {
        log.error("依赖服务不可用：{}", e.getMessage(), e);
        return build(ErrorCode.DEPENDENCY_UNAVAILABLE, ErrorCode.DEPENDENCY_UNAVAILABLE.message());
    }

    /**
     * 9. MyBatis 包装异常：把插件/数据源抛出的业务异常还原出来。
     * <p>
     * 典型场景：{@code @DS("demo")} 库未配置时 {@code SafeRoutingDataSource} 抛
     * {@code DependencyUnavailableException}，会被 MyBatis 包装成 {@code MyBatisSystemException}；
     * 若不还原就会被兜底成 500 A0100（错误语义）。必须还原为 503 A0110。
     */
    @ExceptionHandler(org.mybatis.spring.MyBatisSystemException.class)
    public ResponseEntity<R<Void>> handleMyBatisSystem(org.mybatis.spring.MyBatisSystemException e) {
        BizException biz = findBizException(e);
        if (biz != null) {
            return handleBiz(biz);
        }
        // OBS-004：模块库"配置了但不可达"时，连接失败会被 MyBatis 包成 MyBatisSystemException，
        // 若不识别就会被误报成 500 A0100（系统故障）。F-47/D-25 要求的是 503 A0110。
        Throwable dependency = findCause(e, org.springframework.dao.DataAccessResourceFailureException.class,
                java.sql.SQLException.class);
        if (dependency != null) {
            log.error("数据源不可用（按 503 A0110 处理）：{}", dependency.getMessage());
            return handleDependencyUnavailable(e);
        }
        log.error("MyBatis 系统异常：{}", e.getMessage(), e);
        return build(ErrorCode.SYSTEM_ERROR, ErrorCode.SYSTEM_ERROR.message());
    }

    /** 在异常链中查找指定类型的原因 */
    private Throwable findCause(Throwable throwable, Class<? extends Throwable>... types) {
        Throwable current = throwable;
        int guard = 0;
        while (current != null && guard++ < 32) {
            for (Class<? extends Throwable> type : types) {
                if (type.isInstance(current)) {
                    return current;
                }
            }
            current = current.getCause();
        }
        return null;
    }

    /** 10. 其它数据访问异常（不暴露 SQL） */
    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<R<Void>> handleDataAccess(DataAccessException e) {
        BizException biz = findBizException(e);
        if (biz != null) {
            return handleBiz(biz);
        }
        log.error("数据访问异常：{}", e.getMessage(), e);
        return build(ErrorCode.DATA_PROCESS_ERROR, ErrorCode.DATA_PROCESS_ERROR.message());
    }

    /** 11. 兜底（堆栈只进服务端日志） */
    @ExceptionHandler(Throwable.class)
    public ResponseEntity<R<Void>> handleThrowable(Throwable e) {
        BizException biz = findBizException(e);
        if (biz != null) {
            return handleBiz(biz);
        }
        log.error("未捕获异常", e);
        return build(ErrorCode.SYSTEM_ERROR, ErrorCode.SYSTEM_ERROR.message());
    }

    /** 沿 cause 链查找业务异常（框架异常常被 MyBatis/Spring 包装） */
    private BizException findBizException(Throwable e) {
        Throwable current = e;
        int guard = 0;
        while (current != null && guard++ < 10) {
            if (current instanceof BizException biz) {
                return biz;
            }
            current = current.getCause() == current ? null : current.getCause();
        }
        return null;
    }

    private String firstFieldMessage(List<FieldError> fieldErrors) {
        if (fieldErrors == null || fieldErrors.isEmpty()) {
            return ErrorCode.PARAM_INVALID.message("参数不合法");
        }
        String detail = fieldErrors.get(0).getDefaultMessage();
        return ErrorCode.PARAM_INVALID.message(detail == null ? "参数不合法" : detail);
    }
}
