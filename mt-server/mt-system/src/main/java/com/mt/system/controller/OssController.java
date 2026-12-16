package com.mt.system.controller;

import com.mt.framework.core.PageResult;
import com.mt.framework.core.R;
import com.mt.framework.log.BusinessType;
import com.mt.framework.log.OperLog;
import com.mt.framework.security.RequiresPerm;
import com.mt.system.dto.OssDtos;
import com.mt.system.service.OssFileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * 文件管理（系统管理 · 文件管理菜单）。
 * <p>
 * 租户级：分页、上传、下载、删除；上传走当前租户默认存储配置。
 *
 * @author shang
 */
@Tag(name = "05-文件管理", description = "文件分页 / 上传 / 下载 / 删除")
@RestController
@RequestMapping("/api/system/oss")
public class OssController {

    private final OssFileService ossFileService;

    public OssController(OssFileService ossFileService) {
        this.ossFileService = ossFileService;
    }

    /**
     * 文件分页查询。
     */
    @Operation(summary = "文件分页", description = "权限码：system:oss:list")
    @RequiresPerm("system:oss:list")
    @GetMapping("/page")
    public R<PageResult<OssDtos.FileResp>> page(OssDtos.FileQuery query) {
        return R.ok(ossFileService.page(query));
    }

    /**
     * 上传文件。
     *
     * @param kind file=文档，image=图片
     */
    @Operation(summary = "上传文件", description = "权限码：system:oss:upload；kind=file 或 image")
    @RequiresPerm("system:oss:upload")
    @OperLog(title = "文件管理", businessType = BusinessType.INSERT)
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<Map<String, Object>> upload(@RequestParam("file") MultipartFile file,
                                         @RequestParam(defaultValue = "file") String kind) {
        return R.ok(ossFileService.upload(file, kind));
    }

    /**
     * 按 ossId 下载文件（Content-Disposition 附件）。
     */
    @Operation(summary = "下载文件", description = "权限码：system:oss:download")
    @RequiresPerm("system:oss:download")
    @GetMapping("/{ossId}/download")
    public ResponseEntity<InputStreamResource> download(@PathVariable long ossId) {
        OssFileService.DownloadPayload payload = ossFileService.openDownload(ossId);
        String encoded = URLEncoder.encode(payload.originalName(), StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encoded)
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(new InputStreamResource(payload.stream()));
    }

    /**
     * 删除单条（库表 + 存储对象）。
     */
    @Operation(summary = "删除文件", description = "权限码：system:oss:remove")
    @RequiresPerm("system:oss:remove")
    @OperLog(title = "文件管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ossId}")
    public R<Void> remove(@PathVariable long ossId) {
        ossFileService.remove(ossId);
        return R.ok();
    }

    /**
     * 批量删除。
     */
    @Operation(summary = "批量删除", description = "权限码：system:oss:remove")
    @RequiresPerm("system:oss:remove")
    @OperLog(title = "文件管理", businessType = BusinessType.DELETE)
    @PostMapping("/batch-remove")
    public R<Void> batchRemove(@Valid @RequestBody OssDtos.BatchRemoveReq req) {
        ossFileService.batchRemove(req.ossIds());
        return R.ok();
    }
}
