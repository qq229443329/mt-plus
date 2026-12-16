package com.mt.demo.controller;

import com.mt.demo.dto.DemoProductDtos;
import com.mt.demo.service.DemoProductService;
import com.mt.framework.core.PageResult;
import com.mt.framework.core.R;
import com.mt.framework.log.BusinessType;
import com.mt.framework.log.OperLog;
import com.mt.framework.security.RequiresPerm;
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
 * 接入示例：商品管理。
 * <p>
 * 本 Controller <b>不含</b>任何租户/权限/数据范围代码——全部由框架提供。
 *
 * @author shang
 */
@Tag(name = "10-接入示例", description = "示例商品：零改动权限内核即获得租户隔离/按钮权限/数据范围/多数据源")
@RestController
@RequestMapping("/api/demo/product")
public class DemoProductController {

    private final DemoProductService service;

    public DemoProductController(DemoProductService service) {
        this.service = service;
    }

    @Operation(summary = "商品分页（F-63）", description = "权限码：demo:product:list；受数据范围约束")
    @RequiresPerm("demo:product:list")
    @GetMapping("/page")
    public R<PageResult<DemoProductDtos.Resp>> page(DemoProductDtos.Query query) {
        return R.ok(service.page(query));
    }

    @Operation(summary = "商品详情（F-63）", description = "权限码：demo:product:list；跨租户 A0302、范围外 A0304")
    @RequiresPerm("demo:product:list")
    @GetMapping("/{productId}")
    public R<DemoProductDtos.Resp> detail(@PathVariable long productId) {
        return R.ok(service.detail(productId));
    }

    @Operation(summary = "新增商品（F-63）", description = "权限码：demo:product:add")
    @RequiresPerm("demo:product:add")
    @OperLog(title = "示例商品", businessType = BusinessType.INSERT)
    @PostMapping
    public R<Map<String, Object>> create(@Valid @RequestBody DemoProductDtos.CreateReq req) {
        return R.ok(service.create(req));
    }

    @Operation(summary = "编辑商品（F-63）", description = "权限码：demo:product:edit；先查后写")
    @RequiresPerm("demo:product:edit")
    @OperLog(title = "示例商品", businessType = BusinessType.UPDATE)
    @PutMapping
    public R<Void> update(@Valid @RequestBody DemoProductDtos.UpdateReq req) {
        service.update(req);
        return R.ok();
    }

    @Operation(summary = "删除商品（F-63）", description = "权限码：demo:product:remove；先查后写")
    @RequiresPerm("demo:product:remove")
    @OperLog(title = "示例商品", businessType = BusinessType.DELETE)
    @DeleteMapping("/{productId}")
    public R<Void> remove(@PathVariable long productId) {
        service.remove(productId);
        return R.ok();
    }

    @Operation(summary = "诊断：当前逻辑库名（仅验证 @DS 生效，非业务接口）",
            description = "权限码：demo:product:list；返回 demo 库名，用于证明真的切到了模块独立库")
    @RequiresPerm("demo:product:list")
    @GetMapping("/db-name")
    public R<Map<String, Object>> dbName() {
        return R.ok(Map.of("database", String.valueOf(service.currentDatabase())));
    }
}
