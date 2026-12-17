package com.mt.system.support;

import com.mt.framework.core.BizException;
import com.mt.framework.core.ErrorCode;
import com.mt.system.entity.SysOssConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.BucketAlreadyExistsException;
import software.amazon.awssdk.services.s3.model.BucketAlreadyOwnedByYouException;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.DeleteBucketPolicyRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.PutBucketPolicyRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 存储适配： 兼容协议或 endpoint=local 的本机目录。
 *
 * @author shang
 */
@Slf4j
@Component
public class OssStorageSupport {

    private static final DateTimeFormatter DATE_PATH = DateTimeFormatter.ofPattern("yyyy/MM/dd");

    /**
     * 上传字节到配置对应存储，返回对象键。
     */
    public String upload(SysOssConfig config, long tenantId, String storedFileName, byte[] bytes, String contentType) {
        String objectKey = buildObjectKey(config, storedFileName);
        if (isLocal(config)) {
            Path path = localPath(tenantId, objectKey);
            try {
                Files.createDirectories(path.getParent());
                Files.write(path, bytes);
            } catch (IOException e) {
                log.warn("local upload failed tenant={} key={}", tenantId, objectKey, e);
                throw new BizException(ErrorCode.DATA_PROCESS_ERROR);
            }
            return objectKey;
        }
        validateS3Config(config);
        try (S3Client client = buildClient(config)) {
            PutObjectRequest.Builder put = PutObjectRequest.builder()
                    .bucket(config.getBucketName())
                    .key(objectKey)
                    .contentType(resolveContentType(contentType));
            client.putObject(put.build(), RequestBody.fromBytes(bytes));
        } catch (NoSuchBucketException e) {
            String bucket = config.getBucketName();
            log.error("s3 upload failed bucket not found endpoint={} bucket={}",
                    maskEndpoint(config.getEndpoint()), bucket, e);
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "存储桶「" + bucket + "」不存在，请先在对象存储控制台创建，或在配置页点击「创建桶」（MinIO 等同理）");
        } catch (Exception e) {
            log.error("s3 upload failed endpoint={} bucket={} key={} msg={}",
                    maskEndpoint(config.getEndpoint()), config.getBucketName(), objectKey, e.getMessage(), e);
            throw new BizException(ErrorCode.DATA_PROCESS_ERROR);
        }
        return objectKey;
    }

    /** 按对象键打开输入流 */
    public InputStream openStream(SysOssConfig config, long tenantId, String objectKey) {
        if (isLocal(config)) {
            Path path = localPath(tenantId, objectKey);
            if (!Files.isRegularFile(path)) {
                throw new BizException(ErrorCode.NOT_FOUND);
            }
            try {
                return Files.newInputStream(path);
            } catch (IOException e) {
                throw new BizException(ErrorCode.NOT_FOUND);
            }
        }
        S3Client client = buildClient(config);
        return client.getObject(GetObjectRequest.builder()
                .bucket(config.getBucketName())
                .key(objectKey)
                .build());
    }

    /** 删除存储对象（失败仅记日志） */
    public void deleteObject(SysOssConfig config, long tenantId, String objectKey) {
        if (isLocal(config)) {
            try {
                Files.deleteIfExists(localPath(tenantId, objectKey));
            } catch (IOException e) {
                log.warn("local delete failed key={}", objectKey, e);
            }
            return;
        }
        try (S3Client client = buildClient(config)) {
            client.deleteObject(DeleteObjectRequest.builder()
                    .bucket(config.getBucketName())
                    .key(objectKey)
                    .build());
        } catch (Exception e) {
            log.warn("s3 delete failed key={}", objectKey, e);
        }
    }

    /**
     * 生成对外访问 URL；私有或本地存储时返回系统下载路径。
     */
    public String buildPublicUrl(SysOssConfig config, String objectKey, String downloadPath) {
        if (isLocal(config) || "private".equalsIgnoreCase(config.getAccessPolicy())) {
            return downloadPath;
        }
        String base = trimSlash(resolveBaseUrl(config));
        String key = objectKey.startsWith("/") ? objectKey.substring(1) : objectKey;
        return base + "/" + key;
    }

    /**
     * Test connectivity: local ensures tenant dir; S3 checks endpoint credentials and bucket HEAD.
     *
     * @return storageType local|s3, status ok|bucket_missing, bucketExists boolean
     */
    public Map<String, Object> testStorage(SysOssConfig config, long tenantId) {
        Map<String, Object> data = new HashMap<>();
        if (isLocal(config)) {
            try {
                Files.createDirectories(localTenantRoot(tenantId));
            } catch (IOException e) {
                log.warn("local storage test failed tenant={}", tenantId, e);
                throw new BizException(ErrorCode.DEPENDENCY_UNAVAILABLE);
            }
            data.put("storageType", "local");
            data.put("bucketExists", true);
            data.put("status", "ok");
            return data;
        }
        validateS3Config(config);
        try (S3Client client = buildClient(config)) {
            data.put("storageType", "s3");
            try {
                client.headBucket(HeadBucketRequest.builder().bucket(config.getBucketName()).build());
                data.put("bucketExists", true);
                data.put("status", "ok");
            } catch (NoSuchBucketException e) {
                data.put("bucketExists", false);
                data.put("status", "bucket_missing");
            }
            return data;
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.warn("s3 storage test failed endpoint={} bucket={}",
                    maskEndpoint(config.getEndpoint()), config.getBucketName(), e);
            throw new BizException(ErrorCode.DEPENDENCY_UNAVAILABLE);
        }
    }

    /**
     * Create bucket on S3/MinIO if missing; local mode only ensures tenant directory.
     *
     * @return status created|already_exists|local_ready, created boolean
     */
    public Map<String, Object> ensureBucket(SysOssConfig config, long tenantId) {
        Map<String, Object> data = new HashMap<>();
        if (isLocal(config)) {
            try {
                Files.createDirectories(localTenantRoot(tenantId));
            } catch (IOException e) {
                log.warn("local storage init failed tenant={}", tenantId, e);
                throw new BizException(ErrorCode.DATA_PROCESS_ERROR);
            }
            data.put("storageType", "local");
            data.put("status", "local_ready");
            data.put("created", false);
            return data;
        }
        validateS3Config(config);
        String bucket = config.getBucketName();
        try (S3Client client = buildClient(config)) {
            data.put("storageType", "s3");
            boolean created = false;
            try {
                client.headBucket(HeadBucketRequest.builder().bucket(bucket).build());
            } catch (NoSuchBucketException ignored) {
                try {
                    client.createBucket(CreateBucketRequest.builder().bucket(bucket).build());
                    created = true;
                } catch (BucketAlreadyOwnedByYouException | BucketAlreadyExistsException e) {
                    // bucket present, continue policy sync
                }
            }
            String policyMode = syncBucketAccessPolicy(client, config);
            data.put("status", created ? "created" : "already_exists");
            data.put("created", created);
            data.put("policyMode", policyMode);
            return data;
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.error("s3 create bucket failed endpoint={} bucket={}",
                    maskEndpoint(config.getEndpoint()), bucket, e);
            throw new BizException(ErrorCode.DATA_PROCESS_ERROR);
        }
    }

    /**
     * Apply bucket policy when the bucket already exists; failures are logged only.
     */
    public void trySyncBucketPolicy(SysOssConfig config) {
        if (isLocal(config)) {
            return;
        }
        try {
            validateS3Config(config);
        } catch (BizException e) {
            return;
        }
        String bucket = config.getBucketName();
        try (S3Client client = buildClient(config)) {
            try {
                client.headBucket(HeadBucketRequest.builder().bucket(bucket).build());
            } catch (NoSuchBucketException e) {
                return;
            }
            syncBucketAccessPolicy(client, config);
        } catch (Exception e) {
            log.warn("sync bucket policy skipped bucket={}", bucket, e);
        }
    }

    public boolean usesLocalStorage(SysOssConfig config) {
        return isLocal(config);
    }

    /** 生成存储侧随机文件名 */
    public String generateStoredFileName(String suffix) {
        String ext = suffix == null || suffix.isBlank() ? "" : suffix.startsWith(".") ? suffix : "." + suffix;
        return UUID.randomUUID().toString().replace("-", "") + ext;
    }

    private String buildObjectKey(SysOssConfig config, String storedFileName) {
        String day = LocalDate.now().format(DATE_PATH);
        String prefix = config.getPrefix() == null || config.getPrefix().isBlank()
                ? ""
                : trimSlash(config.getPrefix()) + "/";
        return prefix + day + "/" + storedFileName;
    }

    /**
     * 是否为本地目录存储：endpoint 为 local/file，或解析后主机名为 local（含 http(s)://local/...）。
     */
    private boolean isLocal(SysOssConfig config) {
        if (config.getEndpoint() == null) {
            return false;
        }
        String ep = config.getEndpoint().trim();
        if (ep.isEmpty()) {
            return false;
        }
        if ("local".equalsIgnoreCase(ep) || "file".equalsIgnoreCase(ep)) {
            return true;
        }
        String host = ep;
        if (host.startsWith("http://")) {
            host = host.substring(7);
        } else if (host.startsWith("https://")) {
            host = host.substring(8);
        }
        int slash = host.indexOf('/');
        if (slash >= 0) {
            host = host.substring(0, slash);
        }
        return "local".equalsIgnoreCase(host);
    }

    private Path localTenantRoot(long tenantId) {
        return Path.of(System.getProperty("user.home"), ".mtrbac", "oss", String.valueOf(tenantId));
    }

    private Path localPath(long tenantId, String objectKey) {
        return localTenantRoot(tenantId).resolve(objectKey.replace("/", java.io.File.separator));
    }

    private S3Client buildClient(SysOssConfig config) {
        String endpoint = normalizeEndpoint(config);
        String regionName = config.getRegion() == null || config.getRegion().isBlank()
                ? "us-east-1"
                : config.getRegion().trim();
        S3Configuration s3cfg = S3Configuration.builder()
                .pathStyleAccessEnabled(true)
                .chunkedEncodingEnabled(false)
                .build();
        return S3Client.builder()
                .endpointOverride(URI.create(endpoint))
                .region(Region.of(regionName))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(config.getAccessKey(), config.getSecretKey())))
                .serviceConfiguration(s3cfg)
                .build();
    }

    /**
     * private: remove bucket policy; public/custom: anonymous s3:GetObject only on objects.
     *
     * @return policyMode private|read_only
     */
    private String syncBucketAccessPolicy(S3Client client, SysOssConfig config) {
        String bucket = config.getBucketName();
        if (allowsAnonymousObjectRead(config.getAccessPolicy())) {
            String policy = buildReadOnlyObjectPolicyJson(bucket);
            client.putBucketPolicy(PutBucketPolicyRequest.builder()
                    .bucket(bucket)
                    .policy(policy)
                    .build());
            return "read_only";
        }
        try {
            client.deleteBucketPolicy(DeleteBucketPolicyRequest.builder().bucket(bucket).build());
        } catch (S3Exception e) {
            String code = e.awsErrorDetails() == null ? "" : e.awsErrorDetails().errorCode();
            if (!"NoSuchBucketPolicy".equals(code) && !"NoSuchBucket".equals(code)) {
                throw e;
            }
        }
        return "private";
    }

    private static boolean allowsAnonymousObjectRead(String accessPolicy) {
        if (accessPolicy == null || accessPolicy.isBlank()) {
            return false;
        }
        String p = accessPolicy.trim().toLowerCase();
        return "public".equals(p) || "custom".equals(p);
    }

    private static String buildReadOnlyObjectPolicyJson(String bucket) {
        String resource = "arn:aws:s3:::" + bucket + "/*";
        return """
                {
                  "Version": "2012-10-17",
                  "Statement": [
                    {
                      "Effect": "Allow",
                      "Principal": "*",
                      "Action": ["s3:GetObject"],
                      "Resource": ["%s"]
                    }
                  ]
                }
                """.formatted(resource);
    }

    private static void validateS3Config(SysOssConfig config) {
        if (config.getEndpoint() == null || config.getEndpoint().isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID);
        }
        if (config.getBucketName() == null || config.getBucketName().isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID);
        }
        if (config.getAccessKey() == null || config.getAccessKey().isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID);
        }
        if (config.getSecretKey() == null || config.getSecretKey().isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID);
        }
    }

    private static String resolveContentType(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return "application/octet-stream";
        }
        return contentType.trim();
    }

    private static String maskEndpoint(String endpoint) {
        if (endpoint == null) {
            return "";
        }
        String ep = endpoint.trim();
        return ep.length() > 120 ? ep.substring(0, 120) + "..." : ep;
    }

    private String normalizeEndpoint(SysOssConfig config) {
        String ep = config.getEndpoint().trim();
        if (ep.startsWith("http://") || ep.startsWith("https://")) {
            return ep;
        }
        throw new BizException(ErrorCode.PARAM_INVALID, "endpoint");
    }

    /**
     * Public URL base ending with bucket name (path-style), e.g. https://cdn.example.com/my-bucket
     */
    private String resolveBaseUrl(SysOssConfig config) {
        String bucket = config.getBucketName() == null ? "" : config.getBucketName().trim();
        if (config.getDomain() != null && !config.getDomain().isBlank()) {
            String d = config.getDomain().trim();
            String base;
            if (d.startsWith("http://") || d.startsWith("https://")) {
                base = d;
            } else {
                throw new BizException(ErrorCode.PARAM_INVALID, "domain");
            }
            base = trimSlash(base);
            if (!bucket.isEmpty() && !endsWithBucketSegment(base, bucket)) {
                base = base + "/" + bucket;
            }
            return base;
        }
        return trimSlash(normalizeEndpoint(config)) + "/" + bucket;
    }

    private static boolean endsWithBucketSegment(String baseUrl, String bucket) {
        if (baseUrl == null || bucket == null || bucket.isBlank()) {
            return false;
        }
        String lower = baseUrl.toLowerCase();
        String b = bucket.toLowerCase();
        return lower.endsWith("/" + b) || lower.endsWith("/" + b + "/");
    }

    private static String trimSlash(String s) {
        String t = s.trim();
        while (t.endsWith("/")) {
            t = t.substring(0, t.length() - 1);
        }
        return t;
    }
}
