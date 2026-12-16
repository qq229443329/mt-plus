-- =====================================================================================
-- 增量：文件管理（sys_oss / sys_oss_config + 菜单 1650~1664）— 已有 MySQL 库升级用
-- =====================================================================================

CREATE TABLE IF NOT EXISTS `sys_oss_config` (
  `config_id`      BIGINT        NOT NULL AUTO_INCREMENT              COMMENT '配置ID（主键）',
  `tenant_id`      BIGINT        NOT NULL                             COMMENT '所属租户ID；新增后不可修改',
  `service_name`   VARCHAR(64)   NOT NULL                             COMMENT '服务商（租户内唯一文本）',
  `endpoint`       VARCHAR(255)  NOT NULL                             COMMENT '访问站点；local 表示本机目录存储',
  `domain`         VARCHAR(255)  NULL                                 COMMENT '自定义域名（可选）',
  `access_key`     VARCHAR(200)  NOT NULL                             COMMENT 'AccessKey',
  `secret_key`     VARCHAR(500)  NOT NULL                             COMMENT 'SecretKey',
  `bucket_name`    VARCHAR(100)  NOT NULL                             COMMENT '桶名称',
  `prefix`         VARCHAR(200)  NULL                                 COMMENT '对象键路径前缀（可选）',
  `is_https`       CHAR(1)       NOT NULL DEFAULT '0'                 COMMENT '是否HTTPS：0=否、1=是',
  `access_policy`  VARCHAR(20)   NOT NULL DEFAULT 'private'           COMMENT '桶权限类型：private/public/custom（影响返回的文件URL）',
  `region`         VARCHAR(100)  NULL                                 COMMENT 'S3 区域（可选）',
  `is_default`     CHAR(1)       NOT NULL DEFAULT '0'                 COMMENT '是否默认配置：0=否、1=是',
  `remark`         VARCHAR(500)  NULL                                 COMMENT '备注',
  `create_by`      BIGINT        NOT NULL DEFAULT 0                   COMMENT '创建人用户ID',
  `create_time`    DATETIME      NOT NULL                             COMMENT '创建时间',
  `update_by`      BIGINT        NULL                                 COMMENT '最后修改人用户ID',
  `update_time`    DATETIME      NULL                                 COMMENT '最后修改时间',
  `del_flag`       CHAR(1)       NOT NULL DEFAULT '0'                 COMMENT '删除标记：0=正常、2=已删除',
  PRIMARY KEY (`config_id`),
  UNIQUE KEY `uk_tenant_oss_service` (`tenant_id`, `service_name`, `del_flag`) COMMENT '租户内服务商唯一',
  KEY `idx_oss_config_tenant_default` (`tenant_id`, `is_default`)               COMMENT '按租户取默认配置'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='对象存储配置表';

CREATE TABLE IF NOT EXISTS `sys_oss` (
  `oss_id`         BIGINT        NOT NULL AUTO_INCREMENT              COMMENT '文件ID（主键）',
  `tenant_id`      BIGINT        NOT NULL                             COMMENT '所属租户ID；新增后不可修改',
  `config_id`      BIGINT        NOT NULL                             COMMENT '关联存储配置ID（sys_oss_config.config_id）',
  `service_name`   VARCHAR(64)   NOT NULL                             COMMENT '服务商名称（冗余，便于列表展示）',
  `file_name`      VARCHAR(255)  NOT NULL                             COMMENT '存储侧文件名（如UUID）',
  `original_name`  VARCHAR(255)  NOT NULL                             COMMENT '用户上传时的原始文件名',
  `file_suffix`    VARCHAR(20)   NULL                                 COMMENT '文件后缀（小写，不含点）',
  `url`            VARCHAR(500)  NOT NULL                             COMMENT '对外访问URL或本系统下载路径',
  `object_key`     VARCHAR(500)  NOT NULL                             COMMENT '对象键（桶内路径）',
  `file_size`      BIGINT        NOT NULL DEFAULT 0                   COMMENT '文件大小（字节）',
  `create_by`      BIGINT        NOT NULL DEFAULT 0                   COMMENT '创建人用户ID',
  `create_time`    DATETIME      NOT NULL                             COMMENT '创建时间',
  `update_by`      BIGINT        NULL                                 COMMENT '最后修改人用户ID',
  `update_time`    DATETIME      NULL                                 COMMENT '最后修改时间',
  `del_flag`       CHAR(1)       NOT NULL DEFAULT '0'                 COMMENT '删除标记：0=正常、2=已删除',
  PRIMARY KEY (`oss_id`),
  KEY `idx_oss_tenant_time` (`tenant_id`, `create_time`)                     COMMENT '租户内按上传时间分页',
  KEY `idx_oss_tenant_service` (`tenant_id`, `service_name`)                  COMMENT '按服务商筛选',
  KEY `idx_oss_tenant_config` (`tenant_id`, `config_id`)                        COMMENT '按存储配置筛选'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='已上传文件元数据表';

INSERT INTO sys_menu
  (menu_id, tenant_id, parent_id, menu_name, menu_type, path, component, perms,
   icon, order_num, visible, status, remark, create_by, create_time, update_by, update_time, del_flag)
SELECT 1650, 0, 1000, '文件管理', 'C', 'oss', 'system/oss/index', 'system:oss:list',
       'Folder', 8, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'
FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE tenant_id = 0 AND menu_id = 1650 AND del_flag = '0');

INSERT INTO sys_menu (menu_id, tenant_id, parent_id, menu_name, menu_type, path, component, perms, icon, order_num, visible, status, remark, create_by, create_time, del_flag)
SELECT 1651, 0, 1650, '文件查询', 'F', NULL, NULL, 'system:oss:query', NULL, 1, '0', '0', NULL, 0, NOW(), '0' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE tenant_id = 0 AND menu_id = 1651 AND del_flag = '0');
INSERT INTO sys_menu SELECT 1652, 0, 1650, '文件上传', 'F', NULL, NULL, 'system:oss:upload', NULL, 2, '0', '0', NULL, 0, NOW(), NULL, NULL, '0' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE tenant_id = 0 AND menu_id = 1652);
INSERT INTO sys_menu SELECT 1653, 0, 1650, '文件下载', 'F', NULL, NULL, 'system:oss:download', NULL, 3, '0', '0', NULL, 0, NOW(), NULL, NULL, '0' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE tenant_id = 0 AND menu_id = 1653);
INSERT INTO sys_menu SELECT 1654, 0, 1650, '文件删除', 'F', NULL, NULL, 'system:oss:remove', NULL, 4, '0', '0', NULL, 0, NOW(), NULL, NULL, '0' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE tenant_id = 0 AND menu_id = 1654);
INSERT INTO sys_menu SELECT 1655, 0, 1650, '配置管理入口', 'F', NULL, NULL, 'system:oss:config', NULL, 5, '0', '0', NULL, 0, NOW(), NULL, NULL, '0' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE tenant_id = 0 AND menu_id = 1655);
INSERT INTO sys_menu SELECT 1660, 0, 1650, '存储配置', 'C', 'config', 'system/oss/config/index', 'system:oss:config:list', 'Setting', 1, '1', '0', '隐藏菜单', 0, NOW(), NULL, NULL, '0' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE tenant_id = 0 AND menu_id = 1660);
INSERT INTO sys_menu SELECT 1661, 0, 1660, '配置查询', 'F', NULL, NULL, 'system:oss:config:query', NULL, 1, '0', '0', NULL, 0, NOW(), NULL, NULL, '0' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE tenant_id = 0 AND menu_id = 1661);
INSERT INTO sys_menu SELECT 1662, 0, 1660, '配置新增', 'F', NULL, NULL, 'system:oss:config:add', NULL, 2, '0', '0', NULL, 0, NOW(), NULL, NULL, '0' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE tenant_id = 0 AND menu_id = 1662);
INSERT INTO sys_menu SELECT 1663, 0, 1660, '配置编辑', 'F', NULL, NULL, 'system:oss:config:edit', NULL, 3, '0', '0', NULL, 0, NOW(), NULL, NULL, '0' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE tenant_id = 0 AND menu_id = 1663);
INSERT INTO sys_menu SELECT 1664, 0, 1660, '配置删除', 'F', NULL, NULL, 'system:oss:config:remove', NULL, 4, '0', '0', NULL, 0, NOW(), NULL, NULL, '0' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE tenant_id = 0 AND menu_id = 1664);
INSERT INTO sys_menu SELECT 1665, 0, 1660, '配置测试', 'F', NULL, NULL, 'system:oss:config:test', NULL, 5, '0', '0', NULL, 0, NOW(), NULL, NULL, '0' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE tenant_id = 0 AND menu_id = 1665);
INSERT INTO sys_menu SELECT 1666, 0, 1660, '创建桶', 'F', NULL, NULL, 'system:oss:config:createBucket', NULL, 6, '0', '0', NULL, 0, NOW(), NULL, NULL, '0' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE tenant_id = 0 AND menu_id = 1666);

INSERT INTO sys_role_menu (tenant_id, role_id, menu_id, create_by, create_time, del_flag)
SELECT 0, 1, m.menu_id, 0, NOW(), '0' FROM sys_menu m
WHERE m.tenant_id = 0 AND m.menu_id BETWEEN 1650 AND 1666 AND m.del_flag = '0'
  AND NOT EXISTS (SELECT 1 FROM sys_role_menu rm WHERE rm.tenant_id = 0 AND rm.role_id = 1 AND rm.menu_id = m.menu_id AND rm.del_flag = '0');

INSERT INTO sys_role_menu (tenant_id, role_id, menu_id, create_by, create_time, del_flag)
SELECT 0, 2, m.menu_id, 0, NOW(), '0' FROM sys_menu m
WHERE m.tenant_id = 0 AND m.menu_id BETWEEN 1650 AND 1666 AND m.del_flag = '0'
  AND NOT EXISTS (SELECT 1 FROM sys_role_menu rm WHERE rm.tenant_id = 0 AND rm.role_id = 2 AND rm.menu_id = m.menu_id AND rm.del_flag = '0');