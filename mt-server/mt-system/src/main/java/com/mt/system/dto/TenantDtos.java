package com.mt.system.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 租户模块 DTO。校验文案与 PRD 字段级需求逐字一致。
 *
 * @author shang
 */
public final class TenantDtos {

    private TenantDtos() {
    }

    /** 新增租户（F-02） */
    public record CreateReq(
            @NotBlank(message = "租户编码不能为空")
            @Pattern(regexp = "^[A-Za-z0-9_]{4,20}$", message = "租户编码需为 4–20 位字母、数字或下划线")
            String tenantCode,

            @NotBlank(message = "租户名称不能为空")
            @Size(min = 2, max = 60, message = "租户名称长度需为 2–60 个字符")
            String tenantName,

            @Size(max = 30, message = "联系人长度不能超过 30 个字符")
            String contactPerson,

            @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "请输入正确的手机号")
            String contactPhone,

            @Email(message = "请输入正确的邮箱地址")
            @Size(max = 100, message = "邮箱长度不能超过 100 个字符")
            String contactEmail,

            @Pattern(regexp = "^[01]$", message = "租户状态取值非法")
            String status,

            @Size(max = 500, message = "备注长度不能超过 500 个字符")
            String remark
    ) {
    }

    /** 编辑租户（F-03）：tenantCode 不可改，出现即 A0205 */
    public record UpdateReq(
            Long tenantId,
            @NotBlank(message = "租户名称不能为空")
            @Size(min = 2, max = 60, message = "租户名称长度需为 2–60 个字符")
            String tenantName,
            @Size(max = 30, message = "联系人长度不能超过 30 个字符")
            String contactPerson,
            @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "请输入正确的手机号")
            String contactPhone,
            @Email(message = "请输入正确的邮箱地址")
            @Size(max = 100, message = "邮箱长度不能超过 100 个字符")
            String contactEmail,
            @Size(max = 500, message = "备注长度不能超过 500 个字符")
            String remark,
            /** 仅用于检测"提交了不可改字段" */
            String tenantCode
    ) {
    }

    /** 启停（F-04） */
    public record StatusReq(
            Long tenantId,
            @Pattern(regexp = "^[01]$", message = "租户状态取值非法")
            String status
    ) {
    }

    /** 租户级参数配置（F-06）：值一律字符串 */
    public record ConfigReq(Map<String, String> values) {
    }

    /** 列表行（F-01） */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Resp {
        private Long tenantId;
        private String tenantCode;
        private String tenantName;
        private String contactPerson;
        private String contactPhone;
        private String status;
        private Long userCount;
        private LocalDateTime createTime;
    }

    /** 详情（F-08） */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DetailResp {
        private Long tenantId;
        private String tenantCode;
        private String tenantName;
        private String contactPerson;
        private String contactPhone;
        private String contactEmail;
        private String status;
        private String remark;
        private String extJson;
        private Long userCount;
        private Long roleCount;
        private Long deptCount;
        private LocalDateTime createTime;
        private LocalDateTime updateTime;
    }

    /** 可切换租户下拉（F-07 辅助） */
    public record OptionResp(Long tenantId, String tenantCode, String tenantName, String status) {
    }

    /**
     * 菜单模板同步结果（平台模板 → 租户副本）。
     * <p>示例：{@code menusInserted}=2, {@code menusUpdated}=63, {@code grantsAdded}=2</p>
     */
    public record SyncMenusResp(int menusInserted, int menusUpdated, int grantsAdded) {
    }

    /** 菜单同步预览汇总 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MenuSyncPreviewSummary {
        private Long tenantId;
        /** 平台模板节点总数，示例：63（seed v1.2） */
        private Integer templateTotal;
        /** 租户缺失数，示例：2 */
        private Integer missingCount;
        /** 已一致数，示例：46 */
        private Integer matchedCount;
        /** 存在但字段与模板不一致数，示例：2 */
        private Integer driftCount;
        /** 租户自创、模板中无对应项的菜单数，示例：0 */
        private Integer tenantOnlyCount;
    }

    /** 平台模板节点一行（含与租户的比对状态） */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MenuSyncPreviewItem {
        /** 平台模板 menu_id，示例：1640 */
        private Long templateMenuId;
        /** 父模板 menu_id，根为 null，示例：1000 */
        private Long parentTemplateMenuId;
        /** 菜单名称，示例：系统设置 */
        private String menuName;
        /** M/C/F，示例：C */
        private String menuType;
        private String path;
        private String component;
        /** 权限码，示例：system:settings:list */
        private String perms;
        private Integer orderNum;
        /** MISSING / MATCHED / DRIFT */
        private String matchStatus;
        /** 租户侧 menu_id；缺失时为 null */
        private Long tenantMenuId;
        /** 与模板不一致的字段名，示例：["path","component"] */
        private List<String> driftFields;
    }

    /** 租户独有菜单（模板中未匹配到的节点） */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MenuSyncTenantOnlyItem {
        private Long menuId;
        private Long parentId;
        private String menuName;
        private String menuType;
        private String perms;
        private String path;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MenuSyncPreviewResp {
        private MenuSyncPreviewSummary summary;
        private List<MenuSyncPreviewItem> items;
        private List<MenuSyncTenantOnlyItem> tenantOnlyMenus;
    }

    /** 提交勾选后的同步请求 */
    public record MenuSyncApplyReq(
            List<Long> templateMenuIds,
            /** 是否用模板覆盖租户侧「有差异」的字段 */
            Boolean applyTemplateUpdates,
            /** 是否为所选节点补齐模板角色授权 */
            Boolean syncRoleGrants
    ) {
    }

    /** 参数配置读取（F-06） */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ConfigResp {
        private Long tenantId;
        private Map<String, String> defaults;
        private Map<String, String> values;
        private Map<String, String> effective;
    }

    /**
     * 系统设置（租户级品牌与锁屏）。
     * <p>示例：{@code systemName}="Acme 权限平台", {@code systemLogo}="https://cdn.example.com/logo.png",
     * {@code lockScreenEnabled}=true, {@code lockScreenFailMax}=5</p>
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SystemSettingsResp {
        /** 租户 ID，示例：1 */
        private Long tenantId;
        /** 系统名称（空表示使用前端默认文案），示例：Acme 管理平台 */
        private String systemName;
        /** Logo 地址或 data URL，示例：https://cdn.example.com/logo.png */
        private String systemLogo;
        /** 是否开启锁屏，示例：true */
        private Boolean lockScreenEnabled;
        /** 锁屏错误次数上限，示例：5 */
        private Integer lockScreenFailMax;
        /** 未配置时平台默认锁屏错误次数，示例：5 */
        private Integer defaultLockScreenFailMax;
    }

    /** 保存系统设置（字段可选，仅提交需修改的项） */
    public record SystemSettingsSaveReq(
            String systemName,
            String systemLogo,
            Boolean lockScreenEnabled,
            Integer lockScreenFailMax
    ) {
    }

    /** 登录页品牌（免登录），示例：name="", logo="" 表示回落默认 */
    public record BrandingResp(String systemName, String systemLogo) {
        public static BrandingResp empty() {
            return new BrandingResp("", "");
        }
    }
}
