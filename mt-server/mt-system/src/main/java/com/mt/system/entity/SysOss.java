package com.mt.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.mt.framework.mybatis.TenantBaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 已上传文件元数据（表 sys_oss，租户隔离）。
 *
 * @author shang
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_oss")
public class SysOss extends TenantBaseEntity {

    private static final long serialVersionUID = 1L;

    /** 文件主键 */
    @TableId(value = "oss_id", type = IdType.AUTO)
    private Long ossId;

    /** 关联存储配置 ID */
    private Long configId;

    /** 服务商名称（冗余，便于列表展示） */
    private String serviceName;

    /** 存储侧文件名（UUID 等） */
    private String fileName;

    /** 用户上传时的原始文件名 */
    private String originalName;

    /** 文件后缀（小写，不含点） */
    private String fileSuffix;

    /** 对外 URL 或本系统下载路径 */
    private String url;

    /** 对象键（桶内路径） */
    private String objectKey;

    /** 字节大小 */
    private Long fileSize;
}
