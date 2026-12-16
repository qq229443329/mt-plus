package com.mt.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.mt.framework.mybatis.TenantBaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 对象存储配置（表 sys_oss_config；租户内 service_name 唯一）。
 *
 * @author shang
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_oss_config")
public class SysOssConfig extends TenantBaseEntity {

    private static final long serialVersionUID = 1L;

    @TableId(value = "config_id", type = IdType.AUTO)
    private Long configId;

    /** 服务商名称（文本标识） */
    private String serviceName;

    /** 端点；填 local 表示本机目录存储 */
    private String endpoint;

    /** 自定义域名（可选） */
    private String domain;

    private String accessKey;

    private String secretKey;

    private String bucketName;

    /** 路径前缀 */
    private String prefix;

    /** 是否 HTTPS：0/1 */
    private String isHttps;

    /** 访问策略：private / public / custom */
    private String accessPolicy;

    private String region;

    /** 是否默认配置：0/1 */
    private String isDefault;

    private String remark;
}
