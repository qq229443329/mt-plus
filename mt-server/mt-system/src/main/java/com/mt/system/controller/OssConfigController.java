package com.mt.system.controller;

import com.mt.framework.core.PageResult;
import com.mt.framework.core.R;
import com.mt.framework.log.BusinessType;
import com.mt.framework.log.OperLog;
import com.mt.framework.security.RequiresPerm;
import com.mt.system.dto.OssDtos;
import com.mt.system.service.OssConfigService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 对象存储配置（隐藏菜单：存储配置）。
 * <p>
 * 租户级；同一租户下 serviceName 唯一，可设置一条默认配置供上传使用。
 *
 * @author shang
 */
@Tag(name = "05-存储配置", description = "OSS 配置 CRUD（隐藏页）")
@RestController
@RequestMapping("/api/system/oss/config")
public class OssConfigController {

    private final OssConfigService ossConfigService;

    public OssConfigController(OssConfigService ossConfigService) {
        this.ossConfigService = ossConfigService;
    }

    /** 配置分页列表 */
    @Operation(summary = "配置分页", description = "权限码：system:oss:config:list")
    @RequiresPerm("system:oss:config:list")
    @GetMapping("/page")
    public R<PageResult<OssDtos.ConfigResp>> page(OssDtos.ConfigQuery query) {
        return R.ok(ossConfigService.page(query));
    }

    /** 配置详情（密钥脱敏展示，不含 secretKey） */
    @Operation(summary = "配置详情", description = "权限码：system:oss:config:query")
    @RequiresPerm("system:oss:config:query")
    @GetMapping("/{configId}")
    public R<OssDtos.ConfigDetailResp> detail(@PathVariable long configId) {
        return R.ok(ossConfigService.detail(configId));
    }

    /** 新增配置 */
    @Operation(summary = "新增配置", description = "权限码：system:oss:config:add")
    @RequiresPerm("system:oss:config:add")
    @OperLog(title = "存储配置", businessType = BusinessType.INSERT)
    @PostMapping
    public R<Map<String, Object>> create(@Valid @RequestBody OssDtos.ConfigCreateReq req) {
        return R.ok(ossConfigService.create(req));
    }

    /** 修改配置 */
    @Operation(summary = "修改配置", description = "权限码：system:oss:config:edit")
    @RequiresPerm("system:oss:config:edit")
    @OperLog(title = "存储配置", businessType = BusinessType.UPDATE)
    @PutMapping
    public R<Void> update(@Valid @RequestBody OssDtos.ConfigUpdateReq req) {
        ossConfigService.update(req);
        return R.ok();
    }

    /** 删除配置（默认配置、仍有关联文件时禁止） */
    @Operation(summary = "删除配置", description = "权限码：system:oss:config:remove")
    @RequiresPerm("system:oss:config:remove")
    @OperLog(title = "存储配置", businessType = BusinessType.DELETE)
    @DeleteMapping("/{configId}")
    public R<Void> remove(@PathVariable long configId) {
        ossConfigService.remove(configId);
        return R.ok();
    }

    @Operation(summary = "Test storage", description = "perm: system:oss:config:test")
    @RequiresPerm("system:oss:config:test")
    @OperLog(title = "OSS config", businessType = BusinessType.OTHER)
    @PostMapping("/{configId}/test")
    public R<Map<String, Object>> test(@PathVariable long configId) {
        return R.ok(ossConfigService.testStorage(configId));
    }

    @Operation(summary = "Create bucket", description = "perm: system:oss:config:createBucket")
    @RequiresPerm("system:oss:config:createBucket")
    @OperLog(title = "OSS config", businessType = BusinessType.OTHER)
    @PostMapping("/{configId}/create-bucket")
    public R<Map<String, Object>> createBucket(@PathVariable long configId) {
        return R.ok(ossConfigService.createBucket(configId));
    }
}
