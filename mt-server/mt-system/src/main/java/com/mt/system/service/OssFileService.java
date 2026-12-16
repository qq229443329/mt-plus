package com.mt.system.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mt.framework.core.BizException;
import com.mt.framework.core.ErrorCode;
import com.mt.framework.core.PageResult;
import com.mt.framework.tenant.TenantContext;
import com.mt.system.dto.OssDtos;
import com.mt.system.entity.SysOss;
import com.mt.system.entity.SysOssConfig;
import com.mt.system.entity.SysUser;
import com.mt.system.mapper.SysOssMapper;
import com.mt.system.mapper.SysUserMapper;
import com.mt.system.support.OssStorageSupport;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 文件管理业务：分页、上传、下载、删除（使用默认存储配置）。
 *
 * @author shang
 */
@Service
public class OssFileService {

    private static final long MAX_FILE_BYTES = 5L * 1024 * 1024;
    private static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024;
    private static final Set<String> FILE_EXT = Set.of(
            "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "pdf");
    private static final Set<String> IMAGE_EXT = Set.of("png", "jpg", "jpeg");

    private final SysOssMapper ossMapper;
    private final OssConfigService ossConfigService;
    private final OssStorageSupport storageSupport;
    private final SysUserMapper userMapper;

    public OssFileService(SysOssMapper ossMapper,
                          OssConfigService ossConfigService,
                          OssStorageSupport storageSupport,
                          SysUserMapper userMapper) {
        this.ossMapper = ossMapper;
        this.ossConfigService = ossConfigService;
        this.storageSupport = storageSupport;
        this.userMapper = userMapper;
    }

    /** 文件分页（附带上传人昵称） */
    public PageResult<OssDtos.FileResp> page(OssDtos.FileQuery query) {
        query.validate();
        Page<SysOss> page = new Page<>(query.resolvePageNum(), query.resolvePageSize());
        var wrapper = Wrappers.<SysOss>lambdaQuery();
        if (hasText(query.getFileName())) {
            wrapper.like(SysOss::getFileName, query.getFileName().trim());
        }
        if (hasText(query.getOriginalName())) {
            wrapper.like(SysOss::getOriginalName, query.getOriginalName().trim());
        }
        if (hasText(query.getFileSuffix())) {
            wrapper.like(SysOss::getFileSuffix, query.getFileSuffix().trim());
        }
        if (hasText(query.getServiceName())) {
            wrapper.like(SysOss::getServiceName, query.getServiceName().trim());
        }
        if (query.getCreateTimeBegin() != null) {
            wrapper.ge(SysOss::getCreateTime, query.getCreateTimeBegin());
        }
        if (query.getCreateTimeEnd() != null) {
            wrapper.le(SysOss::getCreateTime, query.getCreateTimeEnd());
        }
        wrapper.orderByDesc(SysOss::getOssId);
        IPage<SysOss> result = ossMapper.selectPage(page, wrapper);
        Map<Long, String> nicknames = loadNicknames(result.getRecords());
        List<OssDtos.FileResp> list = result.getRecords().stream()
                .map(r -> toResp(r, nicknames.get(r.getCreateBy())))
                .toList();
        return PageResult.of(result.getTotal(), query.resolvePageNum(), query.resolvePageSize(), list);
    }

    /**
     * 上传文件到默认配置。
     *
     * @return ossId、url
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> upload(MultipartFile file, String kind) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "file");
        }
        SysOssConfig config = ossConfigService.findDefaultConfig();
        if (config == null) {
            throw new BizException(ErrorCode.STATE_NOT_ALLOWED, "no default config");
        }
        String original = file.getOriginalFilename() == null ? "file" : file.getOriginalFilename();
        String suffix = extension(original);
        validateUpload(kind, suffix, file.getSize());
        String storedName = storageSupport.generateStoredFileName(suffix);
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new BizException(ErrorCode.DATA_PROCESS_ERROR);
        }
        long tenantId = TenantContext.requireTenantId();
        String objectKey = storageSupport.upload(config, tenantId, storedName, bytes, file.getContentType());
        SysOss entity = new SysOss();
        entity.setConfigId(config.getConfigId());
        entity.setServiceName(config.getServiceName());
        entity.setFileName(storedName);
        entity.setOriginalName(original);
        entity.setFileSuffix(suffix);
        entity.setObjectKey(objectKey);
        entity.setFileSize(file.getSize());
        String downloadProbe = "/api/system/oss/0/download";
        boolean proxyDownload = downloadProbe.equals(
                storageSupport.buildPublicUrl(config, objectKey, downloadProbe));
        if (proxyDownload) {
            entity.setUrl("");
        } else {
            entity.setUrl(storageSupport.buildPublicUrl(config, objectKey, ""));
        }
        ossMapper.insert(entity);
        String downloadPath = "/api/system/oss/" + entity.getOssId() + "/download";
        String url = storageSupport.buildPublicUrl(config, objectKey, downloadPath);
        if (proxyDownload || !url.equals(entity.getUrl())) {
            entity.setUrl(url);
            ossMapper.updateById(entity);
        }
        Map<String, Object> data = new HashMap<>();
        data.put("ossId", entity.getOssId());
        data.put("url", url);
        return data;
    }

    /** 打开下载流（调用方负责关闭 InputStream） */
    public DownloadPayload openDownload(long ossId) {
        SysOss row = requireOss(ossId);
        SysOssConfig config = ossConfigService.requireConfig(row.getConfigId());
        InputStream in = storageSupport.openStream(config, row.getTenantId(), row.getObjectKey());
        return new DownloadPayload(in, row.getOriginalName(), row.getFileSuffix());
    }

    /** 删除单条文件 */
    @Transactional(rollbackFor = Exception.class)
    public void remove(long ossId) {
        SysOss row = requireOss(ossId);
        SysOssConfig config = ossConfigService.requireConfig(row.getConfigId());
        storageSupport.deleteObject(config, row.getTenantId(), row.getObjectKey());
        ossMapper.deleteById(ossId);
    }

    /** 批量删除 */
    @Transactional(rollbackFor = Exception.class)
    public void batchRemove(List<Long> ossIds) {
        if (ossIds == null || ossIds.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "ossIds");
        }
        for (Long id : ossIds) {
            if (id != null) {
                remove(id);
            }
        }
    }

    private SysOss requireOss(long ossId) {
        SysOss row = ossMapper.selectById(ossId);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return row;
    }

    /** 校验扩展名与大小（文档 10MB，图片 5MB） */
    private void validateUpload(String kind, String suffix, long size) {
        String k = kind == null ? "file" : kind.trim().toLowerCase();
        if ("image".equals(k)) {
            if (!IMAGE_EXT.contains(suffix)) {
                throw new BizException(ErrorCode.PARAM_INVALID, "image type");
            }
            if (size > MAX_IMAGE_BYTES) {
                throw new BizException(ErrorCode.PARAM_INVALID, "image size 5MB");
            }
        } else {
            if (!FILE_EXT.contains(suffix)) {
                throw new BizException(ErrorCode.PARAM_INVALID, "file type");
            }
            if (size > MAX_FILE_BYTES) {
                throw new BizException(ErrorCode.PARAM_INVALID, "file size 5MB");
            }
        }
    }

    private static String extension(String filename) {
        int i = filename.lastIndexOf('.');
        if (i < 0 || i == filename.length() - 1) {
            return "";
        }
        return filename.substring(i + 1).toLowerCase();
    }

    private OssDtos.FileResp toResp(SysOss row, String createByName) {
        return new OssDtos.FileResp(
                row.getOssId(),
                row.getFileName(),
                row.getOriginalName(),
                row.getFileSuffix(),
                row.getUrl(),
                row.getCreateTime(),
                row.getCreateBy(),
                createByName,
                row.getServiceName()
        );
    }

    private Map<Long, String> loadNicknames(List<SysOss> rows) {
        Set<Long> ids = new HashSet<>();
        for (SysOss row : rows) {
            if (row.getCreateBy() != null && row.getCreateBy() > 0) {
                ids.add(row.getCreateBy());
            }
        }
        Map<Long, String> map = new HashMap<>();
        if (ids.isEmpty()) {
            return map;
        }
        List<SysUser> users = userMapper.selectList(Wrappers.<SysUser>lambdaQuery().in(SysUser::getUserId, ids));
        for (SysUser u : users) {
            map.put(u.getUserId(), u.getNickname());
        }
        return map;
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    /** 下载载荷 */
    public record DownloadPayload(InputStream stream, String originalName, String suffix) {
    }
}
