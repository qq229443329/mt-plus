package com.mt.framework.core;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 错误码契约测试：与 <b>逐条</b>对齐（25 个错误码 + 成功码，0 新增、0 遗漏）。
 *
 * @author shang
 */
class ErrorCodeTest {

    /** PRD §12 全量清单（顺序与文档一致） */
    private static final List<String> PRD_CODES = List.of(
            "00000",
            "A0100", "A0101", "A0110",
            "A0200", "A0201", "A0202", "A0203", "A0204", "A0205", "A0210", "A0220",
            "A0230", "A0232", "A0233", "A0234", "A0235", "A0236",
            "A0301", "A0302", "A0303", "A0304", "A0305",
            "A0400", "A0401", "A0402");

    @Test
    @DisplayName("枚举数量 = 26（25 个错误码 + 成功码）")
    void count() {
        assertThat(ErrorCode.values()).hasSize(26);
    }

    @Test
    @DisplayName("错误码集合与 PRD §12 完全一致（0 新增、0 遗漏）")
    void codesMatchPrd() {
        List<String> actual = Arrays.stream(ErrorCode.values()).map(ErrorCode::getCode).toList();
        assertThat(actual).containsExactlyElementsOf(PRD_CODES);
    }

    @Test
    @DisplayName("HTTP 状态与 PRD §12 一致")
    void httpStatusMatchPrd() {
        assertThat(ErrorCode.SUCCESS.getHttpStatus()).isEqualTo(200);
        assertThat(ErrorCode.SYSTEM_ERROR.getHttpStatus()).isEqualTo(500);
        assertThat(ErrorCode.DATA_PROCESS_ERROR.getHttpStatus()).isEqualTo(500);
        assertThat(ErrorCode.DEPENDENCY_UNAVAILABLE.getHttpStatus()).isEqualTo(503);
        assertThat(ErrorCode.PARAM_INVALID.getHttpStatus()).isEqualTo(400);
        assertThat(ErrorCode.DUPLICATE_KEY.getHttpStatus()).isEqualTo(409);
        assertThat(ErrorCode.STATE_NOT_ALLOWED.getHttpStatus()).isEqualTo(409);
        assertThat(ErrorCode.NOT_FOUND.getHttpStatus()).isEqualTo(404);
        assertThat(ErrorCode.HAS_RELATION.getHttpStatus()).isEqualTo(409);
        assertThat(ErrorCode.FIELD_NOT_MODIFIABLE.getHttpStatus()).isEqualTo(400);
        assertThat(ErrorCode.PAGE_INVALID.getHttpStatus()).isEqualTo(400);
        assertThat(ErrorCode.ILLEGAL_TENANT_ID.getHttpStatus()).isEqualTo(400);
        assertThat(ErrorCode.UNAUTHENTICATED.getHttpStatus()).isEqualTo(401);
        assertThat(ErrorCode.SESSION_KICKED.getHttpStatus()).isEqualTo(401);
        assertThat(ErrorCode.BAD_CREDENTIALS.getHttpStatus()).isEqualTo(400);
        assertThat(ErrorCode.CAPTCHA_INVALID.getHttpStatus()).isEqualTo(400);
        assertThat(ErrorCode.ACCOUNT_LOCKED.getHttpStatus()).isEqualTo(423);
        assertThat(ErrorCode.ACCOUNT_DISABLED.getHttpStatus()).isEqualTo(401);
        assertThat(ErrorCode.NO_PERMISSION.getHttpStatus()).isEqualTo(403);
        assertThat(ErrorCode.TENANT_MISMATCH.getHttpStatus()).isEqualTo(403);
        assertThat(ErrorCode.TENANT_DISABLED.getHttpStatus()).isEqualTo(403);
        assertThat(ErrorCode.OUT_OF_DATA_SCOPE.getHttpStatus()).isEqualTo(403);
        assertThat(ErrorCode.BUILTIN_PROTECTED.getHttpStatus()).isEqualTo(403);
        assertThat(ErrorCode.PASSWORD_COMPLEXITY.getHttpStatus()).isEqualTo(400);
        assertThat(ErrorCode.OLD_PASSWORD_WRONG.getHttpStatus()).isEqualTo(400);
        assertThat(ErrorCode.SAME_PASSWORD.getHttpStatus()).isEqualTo(400);
    }

    @Test
    @DisplayName("关键文案与 PRD §12 逐字一致")
    void messagesMatchPrd() {
        assertThat(ErrorCode.SUCCESS.message()).isEqualTo("success");
        assertThat(ErrorCode.SYSTEM_ERROR.message()).isEqualTo("系统繁忙，请稍后重试");
        assertThat(ErrorCode.DATA_PROCESS_ERROR.message()).isEqualTo("数据处理失败，请稍后重试");
        assertThat(ErrorCode.DEPENDENCY_UNAVAILABLE.message()).isEqualTo("服务暂不可用，请稍后重试");
        assertThat(ErrorCode.NOT_FOUND.message()).isEqualTo("数据不存在或已被删除");
        assertThat(ErrorCode.ILLEGAL_TENANT_ID.message()).isEqualTo("请求包含非法的租户标识");
        assertThat(ErrorCode.UNAUTHENTICATED.message()).isEqualTo("登录状态已失效，请重新登录");
        assertThat(ErrorCode.SESSION_KICKED.message()).isEqualTo("您的账号已在其他位置登录，当前会话已下线");
        assertThat(ErrorCode.BAD_CREDENTIALS.message()).isEqualTo("账号或密码错误");
        assertThat(ErrorCode.CAPTCHA_INVALID.message()).isEqualTo("验证码错误或已过期，请重新获取");
        assertThat(ErrorCode.ACCOUNT_DISABLED.message()).isEqualTo("账号已被停用，请联系管理员");
        assertThat(ErrorCode.NO_PERMISSION.message()).isEqualTo("您没有该操作的权限");
        assertThat(ErrorCode.TENANT_MISMATCH.message()).isEqualTo("无权访问其他租户的数据");
        assertThat(ErrorCode.TENANT_DISABLED.message()).isEqualTo("所属租户已被停用，请联系平台管理员");
        assertThat(ErrorCode.OUT_OF_DATA_SCOPE.message()).isEqualTo("该数据不在您的数据权限范围内");
        assertThat(ErrorCode.BUILTIN_PROTECTED.message()).isEqualTo("内置数据不允许该操作");
        assertThat(ErrorCode.PASSWORD_COMPLEXITY.message()).isEqualTo("密码需为 8-20 位且同时包含字母和数字");
        assertThat(ErrorCode.OLD_PASSWORD_WRONG.message()).isEqualTo("原密码不正确");
        assertThat(ErrorCode.SAME_PASSWORD.message()).isEqualTo("新密码不能与原密码相同");
    }

    @Test
    @DisplayName("带占位符的文案按参数渲染")
    void placeholderRendering() {
        assertThat(ErrorCode.PARAM_INVALID.message("账号不能为空")).isEqualTo("请求参数校验失败：账号不能为空");
        assertThat(ErrorCode.DUPLICATE_KEY.message("租户编码")).isEqualTo("租户编码已存在，请更换后重试");
        assertThat(ErrorCode.STATE_NOT_ALLOWED.message("请先停用租户")).isEqualTo("当前状态不允许该操作：请先停用租户");
        assertThat(ErrorCode.HAS_RELATION.message("该部门下存在子部门")).isEqualTo("存在关联数据，无法删除：该部门下存在子部门");
        assertThat(ErrorCode.FIELD_NOT_MODIFIABLE.message("username")).isEqualTo("字段「username」不允许修改");
        assertThat(ErrorCode.PAGE_INVALID.message("每页条数需在 1–100 之间")).isEqualTo("分页参数非法：每页条数需在 1–100 之间");
        assertThat(ErrorCode.ACCOUNT_LOCKED.message(7L)).isEqualTo("登录失败次数过多，账号已锁定，请 7 分钟后重试");
    }

    @Test
    @DisplayName("of() 未知码回落 A0100")
    void ofFallback() {
        assertThat(ErrorCode.of("A0301")).isEqualTo(ErrorCode.NO_PERMISSION);
        assertThat(ErrorCode.of("X9999")).isEqualTo(ErrorCode.SYSTEM_ERROR);
    }
}
