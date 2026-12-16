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
import com.mt.system.mapper.SysOssConfigMapper;
import com.mt.system.mapper.SysOssMapper;
import com.mt.system.support.OssStorageSupport;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 对象存储配置业务（租户级 CRUD、默认配置切换）。
 *
 * @author shang
 */
@Service
public class OssConfigService {

    private static final Set<String> ALLOWED_SERVICE_PROVIDERS = Set.of(
            "aliyun", "tencent", "huawei", "qiniu", "minio", "other");
    private static final Pattern HTTP_URL = Pattern.compile("^https?://.+", Pattern.CASE_INSENSITIVE);

    private final SysOssConfigMapper configMapper;
    private final SysOssMapper ossMapper;
    private final OssStorageSupport storageSupport;

    public OssConfigService(SysOssConfigMapper configMapper,
                            SysOssMapper ossMapper,
                            OssStorageSupport storageSupport) {
        this.configMapper = configMapper;
        this.ossMapper = ossMapper;
        this.storageSupport = storageSupport;
    }

    /** 配置分页查询 */
    public PageResult<OssDtos.ConfigResp> page(OssDtos.ConfigQuery query) {
        query.validate();
        Page<SysOssConfig> page = new Page<>(query.resolvePageNum(), query.resolvePageSize());
        var wrapper = Wrappers.<SysOssConfig>lambdaQuery();
        if (hasText(query.getServiceName())) {
            wrapper.like(SysOssConfig::getServiceName, query.getServiceName().trim());
        }
        if (hasText(query.getBucketName())) {
            wrapper.like(SysOssConfig::getBucketName, query.getBucketName().trim());
        }
        if (hasText(query.getIsDefault())) {
            wrapper.eq(SysOssConfig::getIsDefault, query.getIsDefault().trim());
        }
        wrapper.orderByDesc(SysOssConfig::getConfigId);
        IPage<SysOssConfig> result = configMapper.selectPage(page, wrapper);
        return PageResult.of(result.getTotal(), query.resolvePageNum(), query.resolvePageSize(),
                result.getRecords().stream().map(this::toResp).toList());
    }

    /** 配置详情 */
    public OssDtos.ConfigDetailResp detail(long configId) {
        SysOssConfig row = requireConfig(configId);
        return new OssDtos.ConfigDetailResp(
                row.getConfigId(),
                row.getServiceName(),
                row.getEndpoint(),
                row.getDomain(),
                row.getAccessKey(),
                row.getSecretKey(),
                row.getBucketName(),
                row.getPrefix(),
                row.getRegion(),
                row.getAccessPolicy(),
                row.getIsDefault(),
                row.getIsHttps(),
                row.getRemark()
        );
    }

    /** 新增配置；设为默认时会清除同租户其它默认项 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(OssDtos.ConfigCreateReq req) {
        String serviceName = req.serviceName().trim();
        validateConfigInput(serviceName, req.endpoint(), req.domain(), req.accessKey(), req.secretKey(),
                req.bucketName());
        assertServiceNameUnique(null, serviceName);
        SysOssConfig entity = new SysOssConfig();
        fillFromCreate(entity, req, serviceName);
        if (isDefaultOn(req.isDefault())) {
            configMapper.clearDefault(TenantContext.requireTenantId());
            entity.setIsDefault("1");
        } else {
            entity.setIsDefault("0");
        }
        configMapper.insert(entity);
        storageSupport.trySyncBucketPolicy(entity);
        Map<String, Object> data = new HashMap<>();
        data.put("configId", entity.getConfigId());
        return data;
    }

    /** 修改配置 */
    @Transactional(rollbackFor = Exception.class)
    public void update(OssDtos.ConfigUpdateReq req) {
        if (req.configId() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "configId");
        }
        SysOssConfig existing = requireConfig(req.configId());
        String serviceName = req.serviceName().trim();
        validateConfigInput(serviceName, req.endpoint(), req.domain(), req.accessKey(), req.secretKey(),
                req.bucketName());
        assertServiceNameUnique(req.configId(), serviceName);
        if (isDefaultOn(req.isDefault())) {
            configMapper.clearDefault(existing.getTenantId());
        }
        SysOssConfig update = new SysOssConfig();
        update.setConfigId(req.configId());
        update.setServiceName(serviceName);
        String endpoint = req.endpoint().trim();
        update.setEndpoint(endpoint);
        update.setDomain(trimToNull(req.domain()));
        update.setAccessKey(req.accessKey().trim());
        update.setSecretKey(req.secretKey().trim());
        update.setBucketName(req.bucketName().trim());
        update.setPrefix(trimToNull(req.prefix()));
        update.setIsHttps(deriveIsHttps(endpoint));
        update.setAccessPolicy(normalizePolicy(req.accessPolicy(), existing.getAccessPolicy()));
        update.setRegion(trimToNull(req.region()));
        update.setIsDefault(isDefaultOn(req.isDefault()) ? "1" : "0");
        update.setRemark(req.remark());
        configMapper.updateById(update);
        storageSupport.trySyncBucketPolicy(requireConfig(req.configId()));
    }

    /** 删除配置（默认项或仍有关联文件时不允许） */
    @Transactional(rollbackFor = Exception.class)
    public void remove(long configId) {
        SysOssConfig row = requireConfig(configId);
        if ("1".equals(row.getIsDefault())) {
            throw new BizException(ErrorCode.STATE_NOT_ALLOWED, "default config");
        }
        long files = ossMapper.selectCount(Wrappers.<SysOss>lambdaQuery()
                .eq(SysOss::getConfigId, configId));
        if (files > 0) {
            throw new BizException(ErrorCode.HAS_RELATION, "files exist");
        }
        configMapper.deleteById(configId);
    }

    /** 查询当前租户的默认存储配置 */
    public SysOssConfig findDefaultConfig() {
        return configMapper.selectOne(Wrappers.<SysOssConfig>lambdaQuery()
                .eq(SysOssConfig::getIsDefault, "1")
                .last("LIMIT 1"));
    }

    /** Test storage connectivity (S3/MinIO or local directory). */
    public Map<String, Object> testStorage(long configId) {
        SysOssConfig config = requireConfig(configId);
        return storageSupport.testStorage(config, TenantContext.requireTenantId());
    }

    /** Create bucket on object storage if missing; local mode initializes tenant dir only. */
    public Map<String, Object> createBucket(long configId) {
        SysOssConfig config = requireConfig(configId);
        return storageSupport.ensureBucket(config, TenantContext.requireTenantId());
    }

    /** 按主键加载配置，不存在抛 NOT_FOUND */
    public SysOssConfig requireConfig(long configId) {
        SysOssConfig row = configMapper.selectById(configId);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return row;
    }

    private void fillFromCreate(SysOssConfig entity, OssDtos.ConfigCreateReq req, String serviceName) {
        String endpoint = req.endpoint().trim();
        entity.setServiceName(serviceName);
        entity.setEndpoint(endpoint);
        entity.setDomain(trimToNull(req.domain()));
        entity.setAccessKey(req.accessKey().trim());
        entity.setSecretKey(req.secretKey().trim());
        entity.setBucketName(req.bucketName().trim());
        entity.setPrefix(trimToNull(req.prefix()));
        entity.setIsHttps(deriveIsHttps(endpoint));
        entity.setAccessPolicy(normalizePolicy(req.accessPolicy(), "private"));
        entity.setRegion(trimToNull(req.region()));
        entity.setRemark(req.remark());
    }

    private void assertServiceNameUnique(Long configId, String serviceName) {
        var wrapper = Wrappers.<SysOssConfig>lambdaQuery().eq(SysOssConfig::getServiceName, serviceName);
        if (configId != null) {
            wrapper.ne(SysOssConfig::getConfigId, configId);
        }
        if (configMapper.selectCount(wrapper) > 0) {
            throw new BizException(ErrorCode.DUPLICATE_KEY, "service");
        }
    }

    private OssDtos.ConfigResp toResp(SysOssConfig row) {
        return new OssDtos.ConfigResp(
                row.getConfigId(),
                row.getServiceName(),
                row.getEndpoint(),
                row.getDomain(),
                maskAccessKey(row.getAccessKey()),
                row.getBucketName(),
                row.getPrefix(),
                row.getRegion(),
                row.getAccessPolicy(),
                row.getIsDefault(),
                row.getIsHttps(),
                row.getRemark(),
                row.getCreateTime()
        );
    }

    /** AccessKey 列表脱敏展示 */
    static String maskAccessKey(String accessKey) {
        if (accessKey == null || accessKey.length() <= 8) {
            return "****";
        }
        return accessKey.substring(0, 4) + "****" + accessKey.substring(accessKey.length() - 4);
    }

    private static boolean isDefaultOn(String isDefault) {
        return "1".equals(isDefault) || "true".equalsIgnoreCase(String.valueOf(isDefault));
    }

    private static String normalizeYesNo(String value, String defaultVal) {
        if (value == null || value.isBlank()) {
            return defaultVal;
        }
        return "1".equals(value) || "true".equalsIgnoreCase(value) ? "1" : "0";
    }

    private static String normalizePolicy(String value, String defaultVal) {
        if (value == null || value.isBlank()) {
            return defaultVal;
        }
        String p = value.trim().toLowerCase();
        if ("public".equals(p) || "custom".equals(p)) {
            return p;
        }
        return "private";
    }

    private static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    /**
     * Validates OSS config fields: provider dict value, http(s) URLs, keys, bucket; no local endpoint.
     */
    private static void validateConfigInput(String serviceName, String endpoint, String domain,
                                            String accessKey, String secretKey, String bucketName) {
        if (serviceName == null || !ALLOWED_SERVICE_PROVIDERS.contains(serviceName.toLowerCase())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "serviceName");
        }
        requireHttpUrl(endpoint, "endpoint");
        rejectLocalEndpoint(endpoint);
        if (domain != null && !domain.isBlank()) {
            requireHttpUrl(domain, "domain");
        }
        if (accessKey == null || accessKey.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "accessKey");
        }
        if (bucketName == null || bucketName.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "bucketName");
        }
        if (secretKey == null || secretKey.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "secretKey");
        }
    }

    private static void requireHttpUrl(String url, String field) {
        if (url == null || url.isBlank() || !HTTP_URL.matcher(url.trim()).matches()) {
            throw new BizException(ErrorCode.PARAM_INVALID, field);
        }
    }

    private static void rejectLocalEndpoint(String endpoint) {
        String ep = endpoint.trim().toLowerCase();
        if ("local".equals(ep) || "file".equals(ep)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "endpoint");
        }
        if (ep.startsWith("http://local") || ep.startsWith("https://local")
                || ep.contains("://local/") || ep.endsWith("://local")) {
            throw new BizException(ErrorCode.PARAM_INVALID, "endpoint");
        }
    }

    private static String deriveIsHttps(String httpUrl) {
        return httpUrl != null && httpUrl.trim().toLowerCase().startsWith("https://") ? "1" : "0";
    }
}
