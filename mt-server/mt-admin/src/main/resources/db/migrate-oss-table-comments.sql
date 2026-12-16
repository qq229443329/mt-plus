-- =====================================================================================
-- 增量：为已存在的 sys_oss_config / sys_oss 补全表注释与字段注释（可重复执行）
-- 适用：此前已执行 migrate-oss-feature.sql 但建表时未带 COMMENT 的库
-- =====================================================================================

ALTER TABLE `sys_oss_config` COMMENT='对象存储配置表；租户内按服务商唯一';

ALTER TABLE `sys_oss_config`
  MODIFY COLUMN `config_id`      BIGINT        NOT NULL AUTO_INCREMENT              COMMENT '配置ID（主键）',
  MODIFY COLUMN `tenant_id`      BIGINT        NOT NULL                             COMMENT '所属租户ID；新增后不可修改',
  MODIFY COLUMN `service_name`   VARCHAR(64)   NOT NULL                             COMMENT '服务商（租户内唯一文本）',
  MODIFY COLUMN `endpoint`       VARCHAR(255)  NOT NULL                             COMMENT '访问站点；local 表示本机目录存储',
  MODIFY COLUMN `domain`         VARCHAR(255)  NULL                                 COMMENT '自定义域名（可选）',
  MODIFY COLUMN `access_key`     VARCHAR(200)  NOT NULL                             COMMENT 'AccessKey',
  MODIFY COLUMN `secret_key`     VARCHAR(500)  NOT NULL                             COMMENT 'SecretKey',
  MODIFY COLUMN `bucket_name`    VARCHAR(100)  NOT NULL                             COMMENT '桶名称',
  MODIFY COLUMN `prefix`         VARCHAR(200)  NULL                                 COMMENT '对象键路径前缀（可选）',
  MODIFY COLUMN `is_https`       CHAR(1)       NOT NULL DEFAULT '0'                 COMMENT '是否HTTPS：0=否、1=是',
  MODIFY COLUMN `access_policy`  VARCHAR(20)   NOT NULL DEFAULT 'private'           COMMENT '桶权限类型：private/public/custom（影响返回的文件URL）',
  MODIFY COLUMN `region`         VARCHAR(100)  NULL                                 COMMENT 'S3 区域（可选）',
  MODIFY COLUMN `is_default`     CHAR(1)       NOT NULL DEFAULT '0'                 COMMENT '是否默认配置：0=否、1=是',
  MODIFY COLUMN `remark`         VARCHAR(500)  NULL                                 COMMENT '备注',
  MODIFY COLUMN `create_by`      BIGINT        NOT NULL DEFAULT 0                   COMMENT '创建人用户ID',
  MODIFY COLUMN `create_time`    DATETIME      NOT NULL                             COMMENT '创建时间',
  MODIFY COLUMN `update_by`      BIGINT        NULL                                 COMMENT '最后修改人用户ID',
  MODIFY COLUMN `update_time`    DATETIME      NULL                                 COMMENT '最后修改时间',
  MODIFY COLUMN `del_flag`       CHAR(1)       NOT NULL DEFAULT '0'                 COMMENT '删除标记：0=正常、2=已删除';

ALTER TABLE `sys_oss` COMMENT='已上传文件元数据表';

ALTER TABLE `sys_oss`
  MODIFY COLUMN `oss_id`         BIGINT        NOT NULL AUTO_INCREMENT              COMMENT '文件ID（主键）',
  MODIFY COLUMN `tenant_id`      BIGINT        NOT NULL                             COMMENT '所属租户ID；新增后不可修改',
  MODIFY COLUMN `config_id`      BIGINT        NOT NULL                             COMMENT '关联存储配置ID（sys_oss_config.config_id）',
  MODIFY COLUMN `service_name`   VARCHAR(64)   NOT NULL                             COMMENT '服务商名称（冗余，便于列表展示）',
  MODIFY COLUMN `file_name`      VARCHAR(255)  NOT NULL                             COMMENT '存储侧文件名（如UUID）',
  MODIFY COLUMN `original_name`  VARCHAR(255)  NOT NULL                             COMMENT '用户上传时的原始文件名',
  MODIFY COLUMN `file_suffix`    VARCHAR(20)   NULL                                 COMMENT '文件后缀（小写，不含点）',
  MODIFY COLUMN `url`            VARCHAR(500)  NOT NULL                             COMMENT '对外访问URL或本系统下载路径',
  MODIFY COLUMN `object_key`     VARCHAR(500)  NOT NULL                             COMMENT '对象键（桶内路径）',
  MODIFY COLUMN `file_size`      BIGINT        NOT NULL DEFAULT 0                   COMMENT '文件大小（字节）',
  MODIFY COLUMN `create_by`      BIGINT        NOT NULL DEFAULT 0                   COMMENT '创建人用户ID',
  MODIFY COLUMN `create_time`    DATETIME      NOT NULL                             COMMENT '创建时间',
  MODIFY COLUMN `update_by`      BIGINT        NULL                                 COMMENT '最后修改人用户ID',
  MODIFY COLUMN `update_time`    DATETIME      NULL                                 COMMENT '最后修改时间',
  MODIFY COLUMN `del_flag`       CHAR(1)       NOT NULL DEFAULT '0'                 COMMENT '删除标记：0=正常、2=已删除';