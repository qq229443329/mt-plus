package com.mt.system.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.mt.framework.core.BizException;
import com.mt.framework.core.ErrorCode;
import com.mt.framework.core.MtConstants;
import com.mt.framework.core.PageResult;
import com.mt.framework.mybatis.LogicalDeleteHelper;
import com.mt.framework.security.AuthProperties;
import com.mt.framework.security.PermissionService;
import com.mt.framework.security.TenantRuntimeConfig;
import com.mt.framework.tenant.TenantContext;
import com.mt.system.dto.TenantDtos;
import com.mt.system.dto.TenantQuery;
import com.mt.system.entity.SysTenant;
import com.mt.system.entity.SysUser;
import com.mt.system.mapper.SysDeptMapper;
import com.mt.system.mapper.SysRoleMapper;
import com.mt.system.mapper.SysTenantMapper;
import com.mt.system.mapper.SysUserMapper;
import com.mt.system.support.PlatformQuerySupport;
import com.mt.system.support.TenantMenuSynchronizer;
import com.mt.system.support.TenantProvisioner;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 租户管理。
 *
 * @author shang
 */
@Slf4j
@Service
public class TenantService {

    /** 租户级参数白名单（F-06）：键 → 取值范围描述 */
    private static final Map<String, String> CONFIG_WHITELIST = new LinkedHashMap<>();

    private static final int SYSTEM_NAME_MAX_LEN = 60;
    private static final int SYSTEM_LOGO_URL_MAX_LEN = 500;
    private static final int SYSTEM_LOGO_DATA_MAX_LEN = 256_000;

    static {
        CONFIG_WHITELIST.put(TenantRuntimeConfig.KEY_TIMEOUT, "300-86400");
        CONFIG_WHITELIST.put(TenantRuntimeConfig.KEY_FAIL_MAX, "3-10");
        CONFIG_WHITELIST.put(TenantRuntimeConfig.KEY_LOCK_MINUTES, "1-1440");
        CONFIG_WHITELIST.put(TenantRuntimeConfig.KEY_MAX_CONCURRENT, "1-20");
        CONFIG_WHITELIST.put(TenantRuntimeConfig.KEY_CAPTCHA_ENABLED, "true/false");
        CONFIG_WHITELIST.put(TenantRuntimeConfig.KEY_SYSTEM_NAME, "string");
        CONFIG_WHITELIST.put(TenantRuntimeConfig.KEY_SYSTEM_LOGO, "string");
        CONFIG_WHITELIST.put(TenantRuntimeConfig.KEY_LOCKSCREEN_ENABLED, "true/false");
        CONFIG_WHITELIST.put(TenantRuntimeConfig.KEY_LOCKSCREEN_FAIL_MAX, "3-10");
    }

    private final SysTenantMapper tenantMapper;
    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysDeptMapper deptMapper;
    private final PlatformQuerySupport platformQuerySupport;
    private final TenantProvisioner tenantProvisioner;
    private final TenantMenuSynchronizer tenantMenuSynchronizer;
    private final TenantRuntimeConfig tenantRuntimeConfig;
    private final PermissionService permissionService;
    private final AuthProperties authProperties;
    private final ObjectMapper objectMapper;

    public TenantService(SysTenantMapper tenantMapper,
                         SysUserMapper userMapper,
                         SysRoleMapper roleMapper,
                         SysDeptMapper deptMapper,
                         PlatformQuerySupport platformQuerySupport,
                         TenantProvisioner tenantProvisioner,
                         TenantMenuSynchronizer tenantMenuSynchronizer,
                         TenantRuntimeConfig tenantRuntimeConfig,
                         PermissionService permissionService,
                         AuthProperties authProperties,
                         ObjectMapper objectMapper) {
        this.tenantMapper = tenantMapper;
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.deptMapper = deptMapper;
        this.platformQuerySupport = platformQuerySupport;
        this.tenantProvisioner = tenantProvisioner;
        this.tenantMenuSynchronizer = tenantMenuSynchronizer;
        this.tenantRuntimeConfig = tenantRuntimeConfig;
        this.permissionService = permissionService;
        this.authProperties = authProperties;
        this.objectMapper = objectMapper;
    }

    // ==================== F-01 分页 ====================
    public PageResult<TenantDtos.Resp> page(TenantQuery query) {
        query.validate();
        Page<SysTenant> page = new Page<>(query.resolvePageNum(), query.resolvePageSize());
        var wrapper = Wrappers.<SysTenant>lambdaQuery();
        if (hasText(query.getTenantCode())) {
            wrapper.like(SysTenant::getTenantCode, query.getTenantCode().trim());
        }
        if (hasText(query.getTenantName())) {
            wrapper.like(SysTenant::getTenantName, query.getTenantName().trim());
        }
        if (hasText(query.getStatus())) {
            wrapper.eq(SysTenant::getStatus, query.getStatus().trim());
        }
        // 平台租户（tenant_id=0）置顶
        wrapper.orderByAsc(SysTenant::getTenantId);
        IPage<SysTenant> result = tenantMapper.selectPage(page, wrapper);

        Map<Long, Long> userCounts = platformQuerySupport.countUsersByTenant();
        List<TenantDtos.Resp> list = new ArrayList<>();
        for (SysTenant tenant : result.getRecords()) {
            list.add(TenantDtos.Resp.builder()
                    .tenantId(tenant.getTenantId())
                    .tenantCode(tenant.getTenantCode())
                    .tenantName(tenant.getTenantName())
                    .contactPerson(tenant.getContactPerson())
                    .contactPhone(tenant.getContactPhone())
                    .status(tenant.getStatus())
                    .userCount(userCounts.getOrDefault(tenant.getTenantId(), 0L))
                    .createTime(tenant.getCreateTime())
                    .build());
        }
        return PageResult.of(result.getTotal(), query.resolvePageNum(), query.resolvePageSize(), list);
    }

    // ==================== F-07 辅助：可切换租户下拉 ====================
    public List<TenantDtos.OptionResp> options() {
        List<SysTenant> tenants = tenantMapper.selectList(Wrappers.<SysTenant>lambdaQuery()
                .eq(SysTenant::getStatus, MtConstants.STATUS_NORMAL)
                .gt(SysTenant::getTenantId, MtConstants.PLATFORM_TENANT_ID)
                .orderByAsc(SysTenant::getTenantId));
        return tenants.stream()
                .map(t -> new TenantDtos.OptionResp(t.getTenantId(), t.getTenantCode(),
                        t.getTenantName(), t.getStatus()))
                .toList();
    }

    // ==================== F-08 详情 ====================
    public TenantDtos.DetailResp detail(long tenantId) {
        SysTenant tenant = requireTenant(tenantId);
        long userCount = TenantContext.runAs(tenantId, 0L, () -> userMapper.selectCount(null));
        long roleCount = TenantContext.runAs(tenantId, 0L, () -> roleMapper.selectCount(null));
        long deptCount = TenantContext.runAs(tenantId, 0L, () -> deptMapper.selectCount(null));
        return TenantDtos.DetailResp.builder()
                .tenantId(tenant.getTenantId())
                .tenantCode(tenant.getTenantCode())
                .tenantName(tenant.getTenantName())
                .contactPerson(tenant.getContactPerson())
                .contactPhone(tenant.getContactPhone())
                .contactEmail(tenant.getContactEmail())
                .status(tenant.getStatus())
                .remark(tenant.getRemark())
                .extJson(tenant.getExtJson())
                .userCount(userCount)
                .roleCount(roleCount)
                .deptCount(deptCount)
                .createTime(tenant.getCreateTime())
                .updateTime(tenant.getUpdateTime())
                .build();
    }

    // ==================== F-02 新增 ====================
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(TenantDtos.CreateReq req) {
        String code = req.tenantCode().trim();
        String name = req.tenantName().trim();
        if (tenantMapper.selectByCode(code) != null) {
            throw new BizException(ErrorCode.DUPLICATE_KEY, "租户编码");
        }
        if (existsName(name, null)) {
            throw new BizException(ErrorCode.DUPLICATE_KEY, "租户名称");
        }
        long operatorId = TenantContext.requireUserId();

        SysTenant tenant = new SysTenant();
        tenant.setTenantCode(code);
        tenant.setTenantName(name);
        tenant.setContactPerson(req.contactPerson());
        tenant.setContactPhone(req.contactPhone());
        tenant.setContactEmail(req.contactEmail());
        tenant.setStatus(hasText(req.status()) ? req.status() : MtConstants.STATUS_NORMAL);
        tenant.setRemark(req.remark());
        // 租户主表无 tenant_id，插入需要上下文（审计字段填充）
        TenantContext.runAs(MtConstants.PLATFORM_TENANT_ID, operatorId, () -> tenantMapper.insert(tenant));

        TenantProvisioner.Result provisioned = tenantProvisioner.provision(tenant.getTenantId(), operatorId);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("tenantId", tenant.getTenantId());
        data.put("menuCopyCount", provisioned.menuCount());
        data.put("roleCopyCount", provisioned.roleCount());
        data.put("roleMenuCopyCount", provisioned.roleMenuCount());
        return data;
    }

    // ==================== F-03 编辑 ====================
    @Transactional(rollbackFor = Exception.class)
    public void update(TenantDtos.UpdateReq req) {
        if (req.tenantId() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "租户ID不能为空");
        }
        if (req.tenantCode() != null) {
            throw new BizException(ErrorCode.FIELD_NOT_MODIFIABLE, "tenantCode");
        }
        SysTenant tenant = requireTenant(req.tenantId());
        String name = req.tenantName().trim();
        if (tenant.getTenantId() == MtConstants.PLATFORM_TENANT_ID
                && !name.equals(tenant.getTenantName())) {
            throw new BizException(ErrorCode.BUILTIN_PROTECTED);
        }
        if (existsName(name, tenant.getTenantId())) {
            throw new BizException(ErrorCode.DUPLICATE_KEY, "租户名称");
        }
        SysTenant update = new SysTenant();
        update.setTenantId(tenant.getTenantId());
        update.setTenantName(name);
        update.setContactPerson(req.contactPerson());
        update.setContactPhone(req.contactPhone());
        update.setContactEmail(req.contactEmail());
        update.setRemark(req.remark());
        tenantMapper.updateById(update);
    }

    // ==================== F-04 启停 ====================
    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(TenantDtos.StatusReq req) {
        if (req.tenantId() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "租户ID不能为空");
        }
        SysTenant tenant = requireTenant(req.tenantId());
        if (tenant.getTenantId() == MtConstants.PLATFORM_TENANT_ID) {
            throw new BizException(ErrorCode.BUILTIN_PROTECTED);
        }
        String target = req.status().trim();
        if (target.equals(tenant.getStatus())) {
            throw new BizException(ErrorCode.STATE_NOT_ALLOWED, "租户已是该状态");
        }
        SysTenant update = new SysTenant();
        update.setTenantId(tenant.getTenantId());
        update.setStatus(target);
        tenantMapper.updateById(update);
        // 停用/启用立即生效（AC-28-2）：清掉 60s 状态缓存，不删会话（D-07）
        tenantRuntimeConfig.evictStatus(tenant.getTenantId());
        log.info("租户状态变更：tenantId={}, {} -> {}", tenant.getTenantId(), tenant.getStatus(), target);
    }

    // ==================== F-05 逻辑删除 ====================
    @Transactional(rollbackFor = Exception.class)
    public void remove(long tenantId) {
        SysTenant tenant = requireTenant(tenantId);
        if (tenant.getTenantId() == MtConstants.PLATFORM_TENANT_ID) {
            throw new BizException(ErrorCode.BUILTIN_PROTECTED);
        }
        if (!MtConstants.STATUS_DISABLED.equals(tenant.getStatus())) {
            throw new BizException(ErrorCode.STATE_NOT_ALLOWED, "请先停用租户");
        }
        long users = TenantContext.runAs(tenantId, 0L, () -> userMapper.selectCount(null));
        if (users > 0) {
            throw new BizException(ErrorCode.HAS_RELATION, "该租户下仍有用户");
        }
        // C-02 / D-17：删除时改写唯一业务列，避免"删除后重建同编码"冲突
        String deletedCode = LogicalDeleteHelper.deletedValue(tenant.getTenantCode(), tenantId,
                LogicalDeleteHelper.MaxLen.TENANT_CODE);
        String deletedName = LogicalDeleteHelper.deletedValue(tenant.getTenantName(), tenantId,
                LogicalDeleteHelper.MaxLen.TENANT_NAME);
        tenantMapper.logicalDelete(tenantId, deletedCode, deletedName);
        tenantRuntimeConfig.evictStatus(tenantId);
    }

    // ==================== 菜单模板同步（存量租户） ====================

    /**
     * 预览平台模板与租户菜单副本差异。
     */
    public TenantDtos.MenuSyncPreviewResp previewMenuSync(long tenantId) {
        SysTenant tenant = requireTenant(tenantId);
        if (tenant.getTenantId() == MtConstants.PLATFORM_TENANT_ID) {
            throw new BizException(ErrorCode.BUILTIN_PROTECTED);
        }
        long operatorId = TenantContext.requireUserId();
        return tenantMenuSynchronizer.preview(tenant.getTenantId(), operatorId);
    }

    /**
     * 按勾选的模板节点同步到租户，并失效该租户用户权限缓存。
     */
    @Transactional(rollbackFor = Exception.class)
    public TenantDtos.SyncMenusResp applyMenuSync(long tenantId, TenantDtos.MenuSyncApplyReq req) {
        SysTenant tenant = requireTenant(tenantId);
        if (tenant.getTenantId() == MtConstants.PLATFORM_TENANT_ID) {
            throw new BizException(ErrorCode.BUILTIN_PROTECTED);
        }
        long operatorId = TenantContext.requireUserId();
        boolean applyUpdates = req.applyTemplateUpdates() != null && req.applyTemplateUpdates();
        boolean syncGrants = req.syncRoleGrants() == null || req.syncRoleGrants();
        TenantMenuSynchronizer.Result result = tenantMenuSynchronizer.syncSelected(
                tenant.getTenantId(),
                operatorId,
                req.templateMenuIds(),
                applyUpdates,
                syncGrants);
        invalidateTenantPermissionCache(tenant.getTenantId(), operatorId);
        return new TenantDtos.SyncMenusResp(result.menusInserted(), result.menusUpdated(), result.grantsAdded());
    }

    private void invalidateTenantPermissionCache(long tenantId, long operatorId) {
        TenantContext.runAs(tenantId, operatorId, () -> {
            List<SysUser> users = userMapper.selectList(Wrappers.<SysUser>lambdaQuery()
                    .eq(SysUser::getDelFlag, "0"));
            if (users.isEmpty()) {
                return;
            }
            List<Long> userIds = users.stream().map(SysUser::getUserId).toList();
            permissionService.invalidate(tenantId, userIds);
        });
    }

    // ==================== F-06 参数配置 ====================
    public TenantDtos.ConfigResp getConfig(long tenantId) {
        SysTenant tenant = requireTenant(tenantId);
        Map<String, String> defaults = platformDefaults();
        Map<String, String> values = readConfig(tenant);
        Map<String, String> effective = new LinkedHashMap<>(defaults);
        effective.putAll(values);
        return TenantDtos.ConfigResp.builder()
                .tenantId(tenant.getTenantId())
                .defaults(defaults)
                .values(values)
                .effective(effective)
                .build();
    }

    // ==================== 系统设置（当前租户展示与锁屏） ====================

    /**
     * 读取指定租户的系统设置（Logo、名称、锁屏开关与错误次数）。
     */
    public TenantDtos.SystemSettingsResp getSystemSettings(long tenantId) {
        SysTenant tenant = requireTenant(tenantId);
        Map<String, String> values = readConfig(tenant);
        boolean lockEnabled = parseBooleanOrDefault(
                values.get(TenantRuntimeConfig.KEY_LOCKSCREEN_ENABLED), true);
        int lockFailMax = parseIntOrDefault(
                values.get(TenantRuntimeConfig.KEY_LOCKSCREEN_FAIL_MAX),
                authProperties.getDefaultLoginFailMax());
        return TenantDtos.SystemSettingsResp.builder()
                .tenantId(tenant.getTenantId())
                .systemName(nullToEmpty(values.get(TenantRuntimeConfig.KEY_SYSTEM_NAME)))
                .systemLogo(nullToEmpty(values.get(TenantRuntimeConfig.KEY_SYSTEM_LOGO)))
                .lockScreenEnabled(lockEnabled)
                .lockScreenFailMax(lockFailMax)
                .defaultLockScreenFailMax(authProperties.getDefaultLoginFailMax())
                .build();
    }

    /**
     * 保存系统设置；仅合并四个键，不影响其它租户参数。
     */
    @Transactional(rollbackFor = Exception.class)
    public TenantDtos.SystemSettingsResp saveSystemSettings(long tenantId, TenantDtos.SystemSettingsSaveReq req) {
        SysTenant tenant = requireTenant(tenantId);
        Map<String, String> patch = new LinkedHashMap<>();
        if (req.systemName() != null) {
            patch.put(TenantRuntimeConfig.KEY_SYSTEM_NAME, req.systemName().trim());
        }
        if (req.systemLogo() != null) {
            patch.put(TenantRuntimeConfig.KEY_SYSTEM_LOGO, req.systemLogo().trim());
        }
        if (req.lockScreenEnabled() != null) {
            patch.put(TenantRuntimeConfig.KEY_LOCKSCREEN_ENABLED, String.valueOf(req.lockScreenEnabled()));
        }
        if (req.lockScreenFailMax() != null) {
            patch.put(TenantRuntimeConfig.KEY_LOCKSCREEN_FAIL_MAX, String.valueOf(req.lockScreenFailMax()));
        }
        for (Map.Entry<String, String> entry : patch.entrySet()) {
            validateConfigValue(entry.getKey(), entry.getValue());
        }
        Map<String, String> values = readConfig(tenant);
        values.putAll(patch);
        SysTenant update = new SysTenant();
        update.setTenantId(tenant.getTenantId());
        update.setExtJson(writeConfig(tenant, values));
        tenantMapper.updateById(update);
        tenantRuntimeConfig.evictConfig(tenant.getTenantId());
        return getSystemSettings(tenantId);
    }

    /**
     * 登录页按租户编码拉取品牌信息（免登录）。
     */
    public TenantDtos.BrandingResp brandingByTenantCode(String tenantCode) {
        if (tenantCode == null || tenantCode.isBlank()) {
            return TenantDtos.BrandingResp.empty();
        }
        SysTenant tenant = tenantMapper.selectByCode(tenantCode.trim());
        if (tenant == null || !"0".equals(tenant.getDelFlag())) {
            return TenantDtos.BrandingResp.empty();
        }
        TenantDtos.SystemSettingsResp settings = getSystemSettings(tenant.getTenantId());
        return new TenantDtos.BrandingResp(settings.getSystemName(), settings.getSystemLogo());
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, String> saveConfig(long tenantId, TenantDtos.ConfigReq req) {
        SysTenant tenant = requireTenant(tenantId);
        Map<String, String> submitted = req.values() == null ? Map.of() : req.values();
        for (Map.Entry<String, String> entry : submitted.entrySet()) {
            String key = entry.getKey();
            if (!CONFIG_WHITELIST.containsKey(key)) {
                throw new BizException(ErrorCode.PARAM_INVALID, "未知的租户参数键：" + key);
            }
            validateConfigValue(key, entry.getValue());
        }
        Map<String, String> values = readConfig(tenant);
        values.putAll(submitted);

        SysTenant update = new SysTenant();
        update.setTenantId(tenant.getTenantId());
        update.setExtJson(writeConfig(tenant, values));
        tenantMapper.updateById(update);

        // 参数变更对已登录会话立即生效（F-06 规则 3）
        tenantRuntimeConfig.evictConfig(tenant.getTenantId());

        Map<String, String> effective = new LinkedHashMap<>(platformDefaults());
        effective.putAll(values);
        return effective;
    }

    private void validateConfigValue(String key, String value) {
        if (value == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "参数值不能为空：" + key);
        }
        String trimmed = value.trim();
        if (TenantRuntimeConfig.KEY_SYSTEM_NAME.equals(key)) {
            if (!trimmed.isEmpty() && trimmed.length() > SYSTEM_NAME_MAX_LEN) {
                throw new BizException(ErrorCode.PARAM_INVALID,
                        "系统名称长度不能超过 " + SYSTEM_NAME_MAX_LEN + " 个字符");
            }
            return;
        }
        if (TenantRuntimeConfig.KEY_SYSTEM_LOGO.equals(key)) {
            if (trimmed.isEmpty()) {
                return;
            }
            validateSystemLogo(trimmed);
            return;
        }
        if (TenantRuntimeConfig.KEY_CAPTCHA_ENABLED.equals(key)
                || TenantRuntimeConfig.KEY_LOCKSCREEN_ENABLED.equals(key)) {
            if (!"true".equalsIgnoreCase(trimmed) && !"false".equalsIgnoreCase(trimmed)) {
                throw new BizException(ErrorCode.PARAM_INVALID, "参数 " + key + " 取值非法，仅支持 true/false");
            }
            return;
        }
        if (trimmed.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "参数值不能为空：" + key);
        }
        int number;
        try {
            number = Integer.parseInt(trimmed);
        } catch (NumberFormatException e) {
            throw new BizException(ErrorCode.PARAM_INVALID, "参数 " + key + " 需为整数");
        }
        String range = CONFIG_WHITELIST.get(key);
        String[] parts = range.split("-");
        int min = Integer.parseInt(parts[0]);
        int max = Integer.parseInt(parts[1]);
        if (number < min || number > max) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "参数 " + key + " 取值越界，允许范围 " + range);
        }
    }

    private Map<String, String> platformDefaults() {
        Map<String, String> defaults = new LinkedHashMap<>();
        defaults.put(TenantRuntimeConfig.KEY_TIMEOUT, String.valueOf(authProperties.getDefaultTimeoutSeconds()));
        defaults.put(TenantRuntimeConfig.KEY_FAIL_MAX, String.valueOf(authProperties.getDefaultLoginFailMax()));
        defaults.put(TenantRuntimeConfig.KEY_LOCK_MINUTES, String.valueOf(authProperties.getDefaultLockMinutes()));
        defaults.put(TenantRuntimeConfig.KEY_MAX_CONCURRENT, String.valueOf(authProperties.getDefaultMaxConcurrent()));
        defaults.put(TenantRuntimeConfig.KEY_CAPTCHA_ENABLED, String.valueOf(authProperties.isCaptchaEnabled()));
        return defaults;
    }

    private Map<String, String> readConfig(SysTenant tenant) {
        Map<String, String> values = new LinkedHashMap<>();
        String json = tenant.getExtJson();
        if (json == null || json.isBlank()) {
            return values;
        }
        try {
            JsonNode config = objectMapper.readTree(json).get("config");
            if (config != null && config.isObject()) {
                config.fields().forEachRemaining(e -> values.put(e.getKey(), e.getValue().asText()));
            }
        } catch (Exception e) {
            log.warn("租户参数解析失败，按未配置处理：tenantId={}", tenant.getTenantId(), e);
        }
        return values;
    }

    private String writeConfig(SysTenant tenant, Map<String, String> values) {
        try {
            ObjectNode root;
            String json = tenant.getExtJson();
            if (json == null || json.isBlank()) {
                root = objectMapper.createObjectNode();
            } else {
                JsonNode parsed = objectMapper.readTree(json);
                root = parsed.isObject() ? (ObjectNode) parsed : objectMapper.createObjectNode();
            }
            ObjectNode config = root.putObject("config");
            values.forEach(config::put);
            return objectMapper.writeValueAsString(root);
        } catch (Exception e) {
            throw new BizException(ErrorCode.DATA_PROCESS_ERROR, "租户参数序列化失败");
        }
    }

    private SysTenant requireTenant(long tenantId) {
        SysTenant tenant = tenantMapper.selectById(tenantId);
        if (tenant == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return tenant;
    }

    private boolean existsName(String name, Long excludeTenantId) {
        var wrapper = Wrappers.<SysTenant>lambdaQuery().eq(SysTenant::getTenantName, name);
        if (excludeTenantId != null) {
            wrapper.ne(SysTenant::getTenantId, excludeTenantId);
        }
        return tenantMapper.selectCount(wrapper) > 0;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private static boolean parseBooleanOrDefault(String raw, boolean fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        return Boolean.parseBoolean(raw.trim());
    }

    private static int parseIntOrDefault(String raw, int fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private void validateSystemLogo(String value) {
        String lower = value.toLowerCase();
        if (lower.startsWith("data:image/")) {
            if (value.length() > SYSTEM_LOGO_DATA_MAX_LEN) {
                throw new BizException(ErrorCode.PARAM_INVALID, "Logo 图片过大，请控制在 200KB 以内");
            }
            return;
        }
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            if (value.length() > SYSTEM_LOGO_URL_MAX_LEN) {
                throw new BizException(ErrorCode.PARAM_INVALID, "Logo 地址过长");
            }
            return;
        }
        throw new BizException(ErrorCode.PARAM_INVALID, "Logo 须为 http(s) 地址或本地上传图片");
    }
}
