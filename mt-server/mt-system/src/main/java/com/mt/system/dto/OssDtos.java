package com.mt.system.dto;

import com.mt.framework.core.PageQuery;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 文件管理与对象存储配置 DTO。
 *
 * @author shang
 */
public final class OssDtos {

    private OssDtos() {
    }

    /**
     * 文件列表查询条件。
     */
    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class FileQuery extends PageQuery {
        /** 存储文件名（服务端生成名），模糊，例：a1b2c3d4.pdf */
        private String fileName;
        /** 原始文件名，模糊，例：合同.pdf */
        private String originalName;
        /** 后缀，模糊，例：pdf */
        private String fileSuffix;
        /** 服务商名称（配置文本），模糊，例：minio */
        private String serviceName;
        /** 上传时间起 */
        private LocalDateTime createTimeBegin;
        /** 上传时间止 */
        private LocalDateTime createTimeEnd;
    }

    /**
     * 文件列表行。
     *
     * @param ossId         主键，例：1001
     * @param fileName      存储文件名，例：f3e2d1c0b9a8.pdf
     * @param originalName  原始文件名，例：采购合同.pdf
     * @param fileSuffix    后缀，例：pdf
     * @param url           访问地址或下载路径，例：/api/system/oss/1001/download
     * @param createTime    上传时间
     * @param createBy      上传人 ID，例：1
     * @param createByName  上传人昵称，例：管理员
     * @param serviceName   服务商，例：local
     */
    public record FileResp(
            Long ossId,
            String fileName,
            String originalName,
            String fileSuffix,
            String url,
            LocalDateTime createTime,
            Long createBy,
            String createByName,
            String serviceName
    ) {
    }

    /**
     * 批量删除请求。
     *
     * @param ossIds 文件主键列表，例：[1001, 1002]
     */
    public record BatchRemoveReq(List<Long> ossIds) {
    }

    /**
     * 存储配置分页查询。
     */
    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class ConfigQuery extends PageQuery {
        /** 服务商名称，模糊 */
        private String serviceName;
        /** 桶名称，模糊 */
        private String bucketName;
        /** 是否默认：0/1 */
        private String isDefault;
    }

    /**
     * 配置列表行（密钥脱敏）。
     */
    public record ConfigResp(
            Long configId,
            String serviceName,
            String endpoint,
            String domain,
            String accessKey,
            String bucketName,
            String prefix,
            String region,
            String accessPolicy,
            String isDefault,
            String isHttps,
            String remark,
            LocalDateTime createTime
    ) {
    }

    /**
     * 存储配置详情（含 SecretKey 明文，供编辑表单回显；无权限时勿调用详情接口）。
     */
    public record ConfigDetailResp(
            Long configId,
            String serviceName,
            String endpoint,
            String domain,
            String accessKey,
            String secretKey,
            String bucketName,
            String prefix,
            String region,
            String accessPolicy,
            String isDefault,
            String isHttps,
            String remark
    ) {
    }

    /** 新增存储配置 */
    public record ConfigCreateReq(
            @NotBlank @Size(min = 1, max = 64) String serviceName,
            @NotBlank @Size(max = 255) String endpoint,
            @Size(max = 255) String domain,
            @NotBlank @Size(max = 200) String accessKey,
            @NotBlank @Size(max = 500) String secretKey,
            @NotBlank @Size(max = 100) String bucketName,
            @Size(max = 200) String prefix,
            String isHttps,
            String accessPolicy,
            @Size(max = 100) String region,
            String isDefault,
            @Size(max = 500) String remark
    ) {
    }

    /** 修改存储配置（secretKey 留空表示不修改） */
    public record ConfigUpdateReq(
            Long configId,
            @NotBlank @Size(min = 1, max = 64) String serviceName,
            @NotBlank @Size(max = 255) String endpoint,
            @Size(max = 255) String domain,
            @NotBlank @Size(max = 200) String accessKey,
            @NotBlank @Size(max = 500) String secretKey,
            @NotBlank @Size(max = 100) String bucketName,
            @Size(max = 200) String prefix,
            String isHttps,
            String accessPolicy,
            @Size(max = 100) String region,
            String isDefault,
            @Size(max = 500) String remark
    ) {
    }
}
