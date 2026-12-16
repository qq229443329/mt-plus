package com.mt.system.controller;

import com.mt.framework.core.PageResult;
import com.mt.framework.log.BusinessType;
import com.mt.framework.log.OperLog;
import com.mt.framework.core.R;
import com.mt.framework.security.RequiresPerm;
import com.mt.system.dto.DictDtos;
import com.mt.system.service.DictService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 数据字典。单表维护 + 前端下拉。
 *
 * @author shang
 */
@Tag(name = "08-数据字典", description = "字典类型 / 字典项 / 前端下拉（P2）")
@RestController
@RequestMapping("/api/system/dict")
public class DictController {

    private final DictService dictService;

    public DictController(DictService dictService) {
        this.dictService = dictService;
    }

    @Operation(summary = "字典类型分页（F-64）", description = "权限码：system:dict:list")
    @RequiresPerm("system:dict:list")
    @GetMapping("/type/page")
    public R<PageResult<DictDtos.TypeResp>> typePage(DictDtos.TypeQuery query) {
        return R.ok(dictService.typePage(query));
    }

    @Operation(summary = "新增字典类型（F-64）", description = "权限码：system:dict:add")
    @RequiresPerm("system:dict:add")
    @OperLog(title = "数据字典", businessType = BusinessType.INSERT)
    @PostMapping("/type")
    public R<Map<String, Object>> createType(@Valid @RequestBody DictDtos.TypeCreateReq req) {
        return R.ok(dictService.createType(req));
    }

    @Operation(summary = "编辑字典类型（F-64）", description = "权限码：system:dict:edit；dictType 不可改（A0205）")
    @RequiresPerm("system:dict:edit")
    @OperLog(title = "数据字典", businessType = BusinessType.UPDATE)
    @PutMapping("/type")
    public R<Void> updateType(@Valid @RequestBody DictDtos.TypeUpdateReq req) {
        dictService.updateType(req);
        return R.ok();
    }

    @Operation(summary = "删除字典类型（F-64）", description = "权限码：system:dict:remove；有字典项 A0204")
    @RequiresPerm("system:dict:remove")
    @OperLog(title = "数据字典", businessType = BusinessType.DELETE)
    @DeleteMapping("/type/{dictTypeId}")
    public R<Void> removeType(@PathVariable long dictTypeId) {
        dictService.removeType(dictTypeId);
        return R.ok();
    }

    @Operation(summary = "字典项列表（前端下拉，C5）", description = "权限码：system:dict:list；仅返回启用项")
    @RequiresPerm("system:dict:list")
    @GetMapping("/data/list")
    public R<List<DictDtos.DataOptionResp>> dataList(@RequestParam String dictType) {
        return R.ok(dictService.dataOptions(dictType));
    }

    @Operation(summary = "字典项分页（管理视角，C9，v1.3 新增）",
            description = "权限码：system:dict:list；status 不传时返回全部状态（含停用），供编辑与启停")
    @RequiresPerm("system:dict:list")
    @GetMapping("/data/page")
    public R<PageResult<DictDtos.DataResp>> dataPage(@Valid DictDtos.DataQuery query) {
        return R.ok(dictService.dataPage(query));
    }

    @Operation(summary = "新增字典项（F-64）", description = "权限码：system:dict:add")
    @RequiresPerm("system:dict:add")
    @OperLog(title = "数据字典", businessType = BusinessType.INSERT)
    @PostMapping("/data")
    public R<Map<String, Object>> createData(@Valid @RequestBody DictDtos.DataCreateReq req) {
        return R.ok(dictService.createData(req));
    }

    @Operation(summary = "编辑字典项（F-64）", description = "权限码：system:dict:edit")
    @RequiresPerm("system:dict:edit")
    @OperLog(title = "数据字典", businessType = BusinessType.UPDATE)
    @PutMapping("/data")
    public R<Void> updateData(@Valid @RequestBody DictDtos.DataUpdateReq req) {
        dictService.updateData(req);
        return R.ok();
    }

    @Operation(summary = "删除字典项（F-64）", description = "权限码：system:dict:remove")
    @RequiresPerm("system:dict:remove")
    @OperLog(title = "数据字典", businessType = BusinessType.DELETE)
    @DeleteMapping("/data/{dictDataId}")
    public R<Void> removeData(@PathVariable long dictDataId) {
        dictService.removeData(dictDataId);
        return R.ok();
    }
}
