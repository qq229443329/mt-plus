package com.mt.framework.core;

import java.util.Arrays;

/**
 * 全局错误码。
 * <p>
 * 硬约束：
 * <ul>
 * <li>业务代码只允许 {@code throw new BizException(ErrorCode.XXX)}；</li>
 * <li>禁止硬编码错误码字符串与文案；</li>
 * <li>{@code httpStatus} 与 一一对应，鉴权异常不得被兜底成 500。</li>
 * </ul>
 *
 * @author shang
 */
public enum ErrorCode {

    /** 成功 */
    SUCCESS("00000", 200, "success", "success"),

    // ---------- 5xx ----------
    SYSTEM_ERROR("A0100", 500, "系统繁忙，请稍后重试", "系统繁忙，请稍后重试"),
    DATA_PROCESS_ERROR("A0101", 500, "数据处理失败，请稍后重试", "数据处理失败，请稍后重试"),
    DEPENDENCY_UNAVAILABLE("A0110", 503, "服务暂不可用，请稍后重试", "服务暂不可用，请稍后重试"),

    // ---------- 400/404/409 通用 ----------
    PARAM_INVALID("A0200", 400, "请求参数校验失败：%s", "请求参数校验失败"),
    DUPLICATE_KEY("A0201", 409, "%s已存在，请更换后重试", "数据已存在，请更换后重试"),
    STATE_NOT_ALLOWED("A0202", 409, "当前状态不允许该操作：%s", "当前状态不允许该操作"),
    NOT_FOUND("A0203", 404, "数据不存在或已被删除", "数据不存在或已被删除"),
    HAS_RELATION("A0204", 409, "存在关联数据，无法删除：%s", "存在关联数据，无法删除"),
    FIELD_NOT_MODIFIABLE("A0205", 400, "字段「%s」不允许修改", "字段不允许修改"),
    PAGE_INVALID("A0210", 400, "分页参数非法：%s", "分页参数非法：每页条数需在 1–100 之间"),
    ILLEGAL_TENANT_ID("A0220", 400, "请求包含非法的租户标识", "请求包含非法的租户标识"),

    // ---------- 401 认证 ----------
    UNAUTHENTICATED("A0230", 401, "登录状态已失效，请重新登录", "登录状态已失效，请重新登录"),
    SESSION_KICKED("A0232", 401, "您的账号已在其他位置登录，当前会话已下线", "您的账号已在其他位置登录，当前会话已下线"),
    BAD_CREDENTIALS("A0233", 400, "账号或密码错误", "账号或密码错误"),
    CAPTCHA_INVALID("A0234", 400, "验证码错误或已过期，请重新获取", "验证码错误或已过期，请重新获取"),
    ACCOUNT_LOCKED("A0235", 423, "登录失败次数过多，账号已锁定，请 %d 分钟后重试",
            "登录失败次数过多，账号已锁定，请 10 分钟后重试"),
    ACCOUNT_DISABLED("A0236", 401, "账号已被停用，请联系管理员", "账号已被停用，请联系管理员"),

    // ---------- 403 授权 ----------
    NO_PERMISSION("A0301", 403, "您没有该操作的权限", "您没有该操作的权限"),
    TENANT_MISMATCH("A0302", 403, "无权访问其他租户的数据", "无权访问其他租户的数据"),
    TENANT_DISABLED("A0303", 403, "所属租户已被停用，请联系平台管理员", "所属租户已被停用，请联系平台管理员"),
    OUT_OF_DATA_SCOPE("A0304", 403, "该数据不在您的数据权限范围内", "该数据不在您的数据权限范围内"),
    BUILTIN_PROTECTED("A0305", 403, "内置数据不允许该操作", "内置数据不允许该操作"),

    // ---------- 400 密码 ----------
    PASSWORD_COMPLEXITY("A0400", 400, "密码需为 8-20 位且同时包含字母和数字", "密码需为 8-20 位且同时包含字母和数字"),
    OLD_PASSWORD_WRONG("A0401", 400, "原密码不正确", "原密码不正确"),
    SAME_PASSWORD("A0402", 400, "新密码不能与原密码相同", "新密码不能与原密码相同");

    private final String code;
    private final int httpStatus;
    private final String template;
    private final String fallback;

    ErrorCode(String code, int httpStatus, String template, String fallback) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.template = template;
        this.fallback = fallback;
    }

    public String getCode() {
        return code;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public String getTemplate() {
        return template;
    }

    /**
     * 渲染最终文案：有参数按模板格式化，无参数返回可读默认文案。
     */
    public String message(Object... args) {
        if (args == null || args.length == 0) {
            return fallback;
        }
        return String.format(template, args);
    }

    public static ErrorCode of(String code) {
        return Arrays.stream(values())
                .filter(e -> e.code.equals(code))
                .findFirst()
                .orElse(SYSTEM_ERROR);
    }

    public boolean isSuccess() {
        return this == SUCCESS;
    }
}
