package com.mt.system.service;

import com.mt.framework.core.BizException;
import com.mt.framework.core.ErrorCode;
import com.mt.framework.security.SessionInfo;
import com.mt.framework.security.SessionService;
import com.mt.framework.security.SessionStore;
import com.mt.framework.tenant.TenantContext;
import com.mt.framework.tenant.TenantInfo;
import com.mt.system.dto.ProfileDtos;
import com.mt.system.entity.SysDept;
import com.mt.system.entity.SysUser;
import com.mt.system.mapper.SysDeptMapper;
import com.mt.system.mapper.SysRoleMapper;
import com.mt.system.mapper.SysUserMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.regex.Pattern;

/**
 * 个人中心。
 * <p>
 * 与「用户管理」的区别：本服务<b>只操作当前会话本人</b>，目标用户恒由会话决定
 * 不接受任何 userId 入参 —— 从接口形状上就杜绝了越权改他人资料。
 *
 * @author shang
 */
@Slf4j
@Service
public class ProfileService {

    /** 密码强度：8–20 位且同时包含字母与数字（与 A0400 文案一致） */
    private static final Pattern PASSWORD_RULE =
            Pattern.compile("^(?=.*[A-Za-z])(?=.*\\d).{8,20}$");

    private final SysUserMapper userMapper;
    private final SysDeptMapper deptMapper;
    private final SysRoleMapper roleMapper;
    private final PasswordEncoder passwordEncoder;
    private final SessionService sessionService;

    public ProfileService(SysUserMapper userMapper,
                          SysDeptMapper deptMapper,
                          SysRoleMapper roleMapper,
                          PasswordEncoder passwordEncoder,
                          SessionService sessionService) {
        this.userMapper = userMapper;
        this.deptMapper = deptMapper;
        this.roleMapper = roleMapper;
        this.passwordEncoder = passwordEncoder;
        this.sessionService = sessionService;
    }

    /** P1：查询本人资料 */
    public ProfileDtos.Resp me() {
        TenantInfo info = requireContext();
        SysUser user = requireSelf(info);
        String deptName = null;
        if (user.getDeptId() != null) {
            SysDept dept = deptMapper.selectById(user.getDeptId());
            deptName = dept == null ? null : dept.getDeptName();
        }
        List<String> roleNames = roleMapper.selectRoleNamesByUser(info.getCurrentTenantId(), user.getUserId());
        SessionInfo session = sessionService.find(info.getSessionId());
        return ProfileDtos.Resp.builder()
                .userId(user.getUserId())
                .username(user.getUsername())
                .nickname(user.getNickname())
                // tenantCode/tenantName/loginTime 取自会话（TenantInfo 不含这些展示字段）
                .tenantCode(session == null ? null : session.getTenantCode())
                .tenantName(session == null ? null : session.getTenantName())
                .deptName(deptName)
                .roleNames(roleNames == null ? List.of() : roleNames)
                .phone(user.getPhone())
                .email(user.getEmail())
                .gender(user.getGender())
                .avatar(user.getAvatar())
                .loginIp(session == null ? null : session.getLoginIp())
                .loginTime(session == null ? null
                        : java.time.LocalDateTime.ofInstant(
                                java.time.Instant.ofEpochMilli(session.getLoginTimeMillis()),
                                java.time.ZoneId.of("Asia/Shanghai")))
                .build();
    }

    /**
     * P2：修改本人资料（username / deptId / roleIds 不可自改）。
     * <p>
     * <b>更新语义（Lead 裁决，写入 api-contract §3 P2）</b>：
     * <ul>
     *   <li>{@code nickname}：必填 2–30；</li>
     *   <li>{@code phone}/{@code email}/{@code avatar}：<b>null 或字段缺失 → 保持原值</b>；
     *       <b>空串 {@code ""} → 清空为 NULL</b>；</li>
     *   <li>{@code gender}：null/缺失 → 保持原值；空串 → {@code A0200}（不允许清空）。</li>
     * </ul>
     * 这样前端"只提交用户改过的字段"是安全的（不会误清头像），同时保留"清除手机号"的能力。
     * <p>
     * 实现要点：不能用"构造实体 + updateById"（null 会被跳过，空串无法落成 NULL），
     * 必须用 {@code LambdaUpdateWrapper.set(column, null)} 才能显式写 NULL。
     */
    @Transactional(rollbackFor = Exception.class)
    public void update(ProfileDtos.UpdateReq req) {
        TenantInfo info = requireContext();
        if (req.username() != null) {
            throw new BizException(ErrorCode.FIELD_NOT_MODIFIABLE, "username");
        }
        if (req.deptId() != null) {
            throw new BizException(ErrorCode.FIELD_NOT_MODIFIABLE, "deptId");
        }
        if (req.roleIds() != null) {
            throw new BizException(ErrorCode.FIELD_NOT_MODIFIABLE, "roleIds");
        }
        if (req.gender() != null && req.gender().isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "性别不允许清空");
        }
        SysUser user = requireSelf(info);

        var wrapper = com.baomidou.mybatisplus.core.toolkit.Wrappers.<SysUser>lambdaUpdate()
                .eq(SysUser::getUserId, user.getUserId())
                .set(SysUser::getNickname, req.nickname().trim())
                .set(SysUser::getUpdateTime, java.time.LocalDateTime.now());
        applyNullable(wrapper, SysUser::getPhone, req.phone());
        applyNullable(wrapper, SysUser::getEmail, req.email());
        applyNullable(wrapper, SysUser::getAvatar, req.avatar());
        if (req.gender() != null) {
            wrapper.set(SysUser::getGender, req.gender());
        }
        userMapper.update(null, wrapper);
        log.info("个人资料更新：tenantId={}, userId={}", info.getCurrentTenantId(), user.getUserId());
    }

    /** null → 不改；"" → 清空为 NULL；其它 → 写入 trim 后的值 */
    private void applyNullable(com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<SysUser> wrapper,
                               com.baomidou.mybatisplus.core.toolkit.support.SFunction<SysUser, ?> column,
                               String value) {
        if (value == null) {
            return;
        }
        wrapper.set(column, value.isBlank() ? null : value.trim());
    }

    /**
     * P3：修改本人密码（F-16）。
     * <p>
     * 校验顺序与错误码：不合规 → {@code A0400}；两次不一致 → {@code A0200}；
     * 旧密码错 → {@code A0401}；新旧相同 → {@code A0402}。
     * <p>
     * 成功后按 <b>F-16 规则 3</b> 删除该用户<b>除当前会话外</b>的全部会话
     * （墓碑原因 {@code credentials} → 其它端再请求返回 {@code A0230}）。
     */
    @Transactional(rollbackFor = Exception.class)
    public void changePassword(ProfileDtos.PasswordReq req) {
        TenantInfo info = requireContext();
        SysUser user = requireSelf(info);

        if (!PASSWORD_RULE.matcher(req.newPassword()).matches()) {
            throw new BizException(ErrorCode.PASSWORD_COMPLEXITY);
        }
        if (!req.newPassword().equals(req.confirmPassword())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "两次输入的密码不一致");
        }
        if (!passwordEncoder.matches(req.oldPassword(), user.getPassword())) {
            throw new BizException(ErrorCode.OLD_PASSWORD_WRONG);
        }
        if (req.newPassword().equals(req.oldPassword())) {
            throw new BizException(ErrorCode.SAME_PASSWORD);
        }

        SysUser update = new SysUser();
        update.setUserId(user.getUserId());
        update.setPassword(passwordEncoder.encode(req.newPassword()));
        userMapper.updateById(update);

        int kicked = sessionService.kickOthers(info.getOwnerTenantId(), user.getUserId(),
                info.getSessionId(), SessionStore.REASON_CREDENTIALS);
        log.info("本人改密成功：tenantId={}, userId={}, 下线其它会话数={}",
                info.getCurrentTenantId(), user.getUserId(), kicked);
    }

    // ==================== 内部 ====================

    private TenantInfo requireContext() {
        TenantInfo info = TenantContext.get();
        if (info == null || info.getSessionId() == null) {
            throw new BizException(ErrorCode.UNAUTHENTICATED);
        }
        return info;
    }

    /** 目标用户恒为当前会话本人（租户拦截器保证只在本租户内查） */
    private SysUser requireSelf(TenantInfo info) {
        SysUser user = userMapper.selectById(info.getUserId());
        if (user == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return user;
    }

    private static String emptyToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
