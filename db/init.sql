-- =====================================================================================
-- mt-plus 数据库完整初始化（合并脚本）
-- =====================================================================================
-- 包含：建库 -> mtrbac 表结构 -> mtrbac 平台种子 -> mtrbac_demo 模块表
-- 执行：mysql -h127.0.0.1 -u root -p < db/init.sql
-- 默认账号：platform / admin / admin123（上线后请改密）
-- =====================================================================================
-- --- 1) 创建逻辑库 -------------------------------------------------------------------

SET NAMES utf8mb4;

-- 系统主库（租户 / 用户 / 权限 / 字典 / OSS 元数据等）
CREATE DATABASE IF NOT EXISTS `mtrbac`
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_0900_ai_ci;

-- 示例模块独立库（MT_PROFILE=full 时 @DS("demo") 使用；仅 demo_product 一张业务表）
CREATE DATABASE IF NOT EXISTS `mtrbac_demo`
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_0900_ai_ci;

-- 读写分离测试时可选（同实例不同库模拟从库，非物理主从）
CREATE DATABASE IF NOT EXISTS `mtrbac_slave`
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_0900_ai_ci;
USE `mtrbac`;
-- =====================================================================================
--  多租户 RBAC 通用框架（mtrbac）— 建表脚本
-- =====================================================================================
-- --- 2) mtrbac 表结构（与 docs/02-design/db-schema.sql 同步）-----------------------------
--  要求：MySQL 8.0+；可重复执行（DROP TABLE + CREATE）；15 张表
-- =====================================================================================
--             或在客户端中整体执行；字符集由 SET NAMES 与表级 DEFAULT CHARSET 双重保证。
-- =====================================================================================
--  【与 data-dictionary.md 的一致性声明】
--  1. 全部字段名、类型、必填性、长度与 data-dictionary.md §2~§11 逐条一致（0 偏差）。
--  2. 唯一索引全部以 tenant_id 为最左前缀，唯一例外是 sys_tenant（字典 §1.2 明确豁免）。
--  3. 普通索引全部以 tenant_id 为最左前缀。
--  4. 【唯一一处受控偏差】sys_user_role / sys_role_menu / sys_role_dept 三张关联表
--     增加了 del_flag 列，并把 del_flag 纳入唯一索引。原因：
--       - data-dictionary.md §1.3 规定"所有业务表（含关联表）必须包含 5 个审计字段"；
--       - user-stories.md AC-17-1 断言 "sys_user_role 中 del_flag=0 行数为 2"；
--       - user-stories.md AC-19-1 断言 "sys_user_role / sys_role_menu 中 del_flag=2"；
--       - PRD F-26 / F-33 要求"逻辑删除旧关联 + 新增新关联"，若唯一索引不含 del_flag，
--         "授权→撤销→再授权"必然触发唯一键冲突。
--     该偏差已在 tech-spec.md §15 D-G2-01 提交 Lead 裁决。
--  5. 【C-02 落地写法】del_flag 参与唯一索引；逻辑删除时由框架统一改写"唯一业务列"
--     为 LEFT(原值, N) + '_d' + LPAD(主键,7,'0')，因此"删除→重建同名→再删除"永不冲突。
--     详见 tech-spec.md §12.2。
-- =====================================================================================

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- =====================================================================================
-- 1. sys_tenant  租户表
-- =====================================================================================
-- 用途：租户主数据。tenant_id = 0 为内置平台租户（不可停用、不可删除）。
-- 例外：本表【不含 tenant_id】列（它本身是租户主表），唯一索引不以 tenant_id 为前缀。
-- 唯一索引：uk_tenant_code(tenant_code)、uk_tenant_name(tenant_name)
-- 逻辑删除：del_flag='2' 时，tenant_code / tenant_name 会被框架改写为带 _d{pk} 后缀。
-- =====================================================================================
DROP TABLE IF EXISTS `sys_tenant`;
CREATE TABLE `sys_tenant` (
  `tenant_id`      BIGINT       NOT NULL AUTO_INCREMENT           COMMENT '租户ID（主键）；0=平台租户，业务新增从1开始',
  `tenant_code`    VARCHAR(20)  NOT NULL                          COMMENT '租户编码，全局唯一，格式 ^[A-Za-z0-9_]{4,20}$，创建后不可修改',
  `tenant_name`    VARCHAR(60)  NOT NULL                          COMMENT '租户名称，全局唯一，长度2-60',
  `contact_person` VARCHAR(30)  NULL     DEFAULT NULL             COMMENT '联系人姓名，长度<=30',
  `contact_phone`  VARCHAR(20)  NULL     DEFAULT NULL             COMMENT '联系人手机号，格式 ^1[3-9]\\d{9}$',
  `contact_email`  VARCHAR(100) NULL     DEFAULT NULL             COMMENT '联系人邮箱，长度<=100',
  `status`         CHAR(1)      NOT NULL DEFAULT '0'              COMMENT '租户状态：0=启用、1=停用；平台租户恒为0',
  `remark`         VARCHAR(500) NULL     DEFAULT NULL             COMMENT '备注，长度<=500',
  `ext_json`       TEXT         NULL                              COMMENT '扩展字段(JSON)。约定：仅 config 子键承载租户级参数(F-06)，其余子键仅存储不参与业务判定',
  `create_by`      BIGINT       NOT NULL DEFAULT 0                COMMENT '创建人用户ID；系统初始化填0',
  `create_time`    DATETIME     NOT NULL                          COMMENT '创建时间',
  `update_by`      BIGINT       NULL     DEFAULT NULL             COMMENT '最后修改人用户ID',
  `update_time`    DATETIME     NULL     DEFAULT NULL             COMMENT '最后修改时间',
  `del_flag`       CHAR(1)      NOT NULL DEFAULT '0'              COMMENT '删除标记：0=正常、2=已删除（不使用1）；平台租户恒为0',
  PRIMARY KEY (`tenant_id`),
  UNIQUE KEY `uk_tenant_code` (`tenant_code`)                     COMMENT '租户编码全局唯一',
  UNIQUE KEY `uk_tenant_name` (`tenant_name`)                     COMMENT '租户名称全局唯一',
  KEY `idx_status` (`status`)                                     COMMENT '按状态筛选（平台视角）'
) ENGINE=InnoDB AUTO_INCREMENT=1 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC
  COMMENT='租户表；tenant_id=0 为内置平台租户，不可停用/删除';

-- =====================================================================================
-- 2. sys_user  用户表
-- =====================================================================================
-- 用途：登录主体。属于唯一租户，可属唯一部门，可绑定多角色。
-- 内置数据：user_id=1 = admin（tenant_id=0），不可停用/删除/改 tenant_id。
-- 唯一索引：uk_tenant_username (tenant_id, username, del_flag)
-- =====================================================================================
DROP TABLE IF EXISTS `sys_user`;
CREATE TABLE `sys_user` (
  `user_id`     BIGINT       NOT NULL AUTO_INCREMENT              COMMENT '用户ID（主键）；1=内置超级管理员 admin',
  `tenant_id`   BIGINT       NOT NULL                             COMMENT '所属租户ID；0=平台租户；新增后不可修改',
  `dept_id`     BIGINT       NULL     DEFAULT NULL                COMMENT '所属部门ID，可空；必须属于同一 tenant_id 的部门',
  `username`    VARCHAR(30)  NOT NULL                             COMMENT '登录账号，租户内唯一，格式 ^[A-Za-z0-9_]{3,30}$，创建后不可修改',
  `nickname`    VARCHAR(30)  NOT NULL                             COMMENT '用户昵称/姓名，长度2-30',
  `password`    VARCHAR(100) NOT NULL                             COMMENT '密码摘要(BCrypt，$2a$ 前缀)；接口出参永不返回',
  `email`       VARCHAR(50)  NULL     DEFAULT NULL                COMMENT '邮箱，长度<=50',
  `phone`       VARCHAR(20)  NULL     DEFAULT NULL                COMMENT '手机号，格式 ^1[3-9]\\d{9}$',
  `gender`      CHAR(1)      NULL     DEFAULT '0'                COMMENT '性别：0=未知、1=男、2=女',
  `avatar`      VARCHAR(255) NULL     DEFAULT NULL                COMMENT '头像地址(URL或相对路径)',
  `status`      CHAR(1)      NOT NULL DEFAULT '0'                 COMMENT '账号状态：0=正常、1=停用；admin 恒为0',
  `login_ip`    VARCHAR(50)  NULL     DEFAULT NULL                COMMENT '最后登录IP，登录成功后回写',
  `login_time`  DATETIME     NULL     DEFAULT NULL                COMMENT '最后登录时间，登录成功后回写',
  `remark`      VARCHAR(500) NULL     DEFAULT NULL                COMMENT '备注，长度<=500',
  `create_by`   BIGINT       NOT NULL DEFAULT 0                   COMMENT '创建人用户ID',
  `create_time` DATETIME     NOT NULL                             COMMENT '创建时间',
  `update_by`   BIGINT       NULL     DEFAULT NULL                COMMENT '最后修改人用户ID',
  `update_time` DATETIME     NULL     DEFAULT NULL                COMMENT '最后修改时间',
  `del_flag`    CHAR(1)      NOT NULL DEFAULT '0'                 COMMENT '删除标记：0=正常、2=已删除',
  PRIMARY KEY (`user_id`),
  UNIQUE KEY `uk_tenant_username` (`tenant_id`, `username`, `del_flag`) COMMENT '租户内账号唯一（含 del_flag，支持删除后重建同名）',
  KEY `idx_tenant_status` (`tenant_id`, `status`)                 COMMENT '租户内按状态筛选',
  KEY `idx_tenant_dept` (`tenant_id`, `dept_id`)                  COMMENT '租户内按部门筛选（数据权限）'
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC
  COMMENT='用户表；登录主体，属于唯一租户';

-- =====================================================================================
-- 3. sys_role  角色表
-- =====================================================================================
-- 用途：权限集合载体，绑定菜单/按钮与数据范围。tenant_id=0 的行为角色模板。
-- 内置数据：1=super_admin、2=tenant_admin、3=tenant_user、4=auditor（均 tenant_id=0）。
-- 唯一索引：uk_tenant_role_key (tenant_id, role_key, del_flag)
--           uk_tenant_role_name (tenant_id, role_name, del_flag)
-- =====================================================================================
DROP TABLE IF EXISTS `sys_role`;
CREATE TABLE `sys_role` (
  `role_id`     BIGINT       NOT NULL AUTO_INCREMENT              COMMENT '角色ID（主键）；1-4 为内置模板角色',
  `tenant_id`   BIGINT       NOT NULL                             COMMENT '所属租户ID；0=平台模板角色；不可修改',
  `role_name`   VARCHAR(30)  NOT NULL                             COMMENT '角色名称，租户内唯一，长度2-30',
  `role_key`    VARCHAR(100) NOT NULL                             COMMENT '角色标识(权限字符)，租户内唯一，格式 ^[a-z][a-z0-9_]{1,99}$；super_admin 仅限 tenant_id=0',
  `role_sort`   INT          NOT NULL DEFAULT 0                   COMMENT '显示顺序（升序，同值允许）',
  `data_scope`  CHAR(1)      NOT NULL DEFAULT '5'                 COMMENT '数据范围：1=全部数据、2=自定义部门、3=本部门、4=本部门及以下、5=仅本人',
  `status`      CHAR(1)      NOT NULL DEFAULT '0'                 COMMENT '角色状态：0=正常、1=停用；停用后该角色权限与数据范围立即失效',
  `remark`      VARCHAR(500) NULL     DEFAULT NULL                COMMENT '备注，长度<=500',
  `create_by`   BIGINT       NOT NULL DEFAULT 0                   COMMENT '创建人用户ID',
  `create_time` DATETIME     NOT NULL                             COMMENT '创建时间',
  `update_by`   BIGINT       NULL     DEFAULT NULL                COMMENT '最后修改人用户ID',
  `update_time` DATETIME     NULL     DEFAULT NULL                COMMENT '最后修改时间',
  `del_flag`    CHAR(1)      NOT NULL DEFAULT '0'                 COMMENT '删除标记：0=正常、2=已删除',
  PRIMARY KEY (`role_id`),
  UNIQUE KEY `uk_tenant_role_key` (`tenant_id`, `role_key`, `del_flag`)   COMMENT '租户内角色标识唯一',
  UNIQUE KEY `uk_tenant_role_name` (`tenant_id`, `role_name`, `del_flag`) COMMENT '租户内角色名称唯一',
  KEY `idx_tenant_status` (`tenant_id`, `status`)                 COMMENT '租户内按状态筛选'
) ENGINE=InnoDB AUTO_INCREMENT=1000 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC
  COMMENT='角色表；权限集合载体，绑定菜单/按钮与数据范围';

-- =====================================================================================
-- 4. sys_menu  菜单/按钮表
-- =====================================================================================
-- 用途：目录(M)/菜单(C)/按钮(F) 资源树。tenant_id=0 为平台内置模板（menu_id 1000-1913），
--       租户创建时复制一份副本（menu_id 由 AUTO_INCREMENT 生成，起点 10000，perms 保持不变）。
-- 唯一索引：uk_tenant_parent_name (tenant_id, parent_id, menu_name)   —— 字典 §5 原样，不含 del_flag
-- 注意：因唯一索引不含 del_flag，删除菜单时必须改写 menu_name（追加 _d{menu_id} 后缀），
--       否则"删除后在同一父级下重建同名菜单"会唯一键冲突（tech-spec §12.2 规则 2）。
-- 注意：perms 的"租户内唯一"由应用层校验（字典 §5 规定返回 A0201），不建唯一索引。
-- =====================================================================================
DROP TABLE IF EXISTS `sys_menu`;
CREATE TABLE `sys_menu` (
  `menu_id`     BIGINT       NOT NULL AUTO_INCREMENT              COMMENT '菜单ID（主键）；模板为1000-1913，租户副本自增起点10000',
  `tenant_id`   BIGINT       NOT NULL                             COMMENT '所属租户ID；0=平台模板；租户副本为租户ID',
  `parent_id`   BIGINT       NOT NULL DEFAULT 0                   COMMENT '上级菜单ID；0=根节点；必须同 tenant_id',
  `menu_name`   VARCHAR(50)  NOT NULL                             COMMENT '菜单名称，同父级下唯一，长度1-50',
  `menu_type`   CHAR(1)      NOT NULL                             COMMENT '菜单类型：M=目录、C=菜单、F=按钮',
  `path`        VARCHAR(200) NULL     DEFAULT NULL                COMMENT '路由地址；M/C 必填（M 以 / 开头，C 为相对路径）；F 为空',
  `component`   VARCHAR(255) NULL     DEFAULT NULL                COMMENT '前端组件路径；C 必填（如 system/user/index）；M/F 为空',
  `perms`       VARCHAR(100) NULL     DEFAULT NULL                COMMENT '权限码，格式 模块:对象:动作；C 填 list/query 码，F 填按钮码',
  `icon`        VARCHAR(100) NULL     DEFAULT NULL                COMMENT '图标标识（前端图标名）',
  `order_num`   INT          NOT NULL DEFAULT 0                   COMMENT '显示顺序（升序）',
  `visible`     CHAR(1)      NOT NULL DEFAULT '0'                 COMMENT '是否显示：0=显示、1=隐藏（隐藏仍参与路由注册，如个人中心）',
  `status`      CHAR(1)      NOT NULL DEFAULT '0'                 COMMENT '菜单状态：0=正常、1=停用；停用后不下发路由、不参与权限集合',
  `remark`      VARCHAR(500) NULL     DEFAULT NULL                COMMENT '备注，长度<=500',
  `create_by`   BIGINT       NOT NULL DEFAULT 0                   COMMENT '创建人用户ID',
  `create_time` DATETIME     NOT NULL                             COMMENT '创建时间',
  `update_by`   BIGINT       NULL     DEFAULT NULL                COMMENT '最后修改人用户ID',
  `update_time` DATETIME     NULL     DEFAULT NULL                COMMENT '最后修改时间',
  `del_flag`    CHAR(1)      NOT NULL DEFAULT '0'                 COMMENT '删除标记：0=正常、2=已删除',
  PRIMARY KEY (`menu_id`),
  UNIQUE KEY `uk_tenant_parent_name` (`tenant_id`, `parent_id`, `menu_name`) COMMENT '租户内同父级菜单名称唯一',
  KEY `idx_tenant_perms` (`tenant_id`, `perms`)                   COMMENT '按权限码反查菜单（租户内）',
  KEY `idx_tenant_parent` (`tenant_id`, `parent_id`, `order_num`) COMMENT '按父级+排序组装菜单树'
) ENGINE=InnoDB AUTO_INCREMENT=10000 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC
  COMMENT='菜单/按钮表；tenant_id=0 为平台模板，租户创建时复制副本';

-- =====================================================================================
-- 5. sys_dept  部门表
-- =====================================================================================
-- 用途：租户内部门树，是数据范围（2/3/4）的判定载体。
-- 唯一索引：uk_tenant_parent_name (tenant_id, parent_id, dept_name, del_flag)
-- =====================================================================================
DROP TABLE IF EXISTS `sys_dept`;
CREATE TABLE `sys_dept` (
  `dept_id`     BIGINT       NOT NULL AUTO_INCREMENT              COMMENT '部门ID（主键）',
  `tenant_id`   BIGINT       NOT NULL                             COMMENT '所属租户ID；不可修改',
  `parent_id`   BIGINT       NOT NULL DEFAULT 0                   COMMENT '上级部门ID；0=根部门；必须同 tenant_id',
  `ancestors`   VARCHAR(500) NOT NULL                             COMMENT '祖先链，逗号分隔的 dept_id 链（根为0，如 0,100,101）；用于 data_scope=4 快速匹配',
  `dept_name`   VARCHAR(30)  NOT NULL                             COMMENT '部门名称，同父级下唯一，长度2-30',
  `order_num`   INT          NOT NULL DEFAULT 0                   COMMENT '显示顺序（升序）',
  `leader`      VARCHAR(30)  NULL     DEFAULT NULL                COMMENT '负责人（文本，不强制关联用户），长度<=30',
  `phone`       VARCHAR(20)  NULL     DEFAULT NULL                COMMENT '联系电话，长度<=20',
  `email`       VARCHAR(50)  NULL     DEFAULT NULL                COMMENT '邮箱，长度<=50',
  `status`      CHAR(1)      NOT NULL DEFAULT '0'                 COMMENT '部门状态：0=正常、1=停用；停用部门不可被新用户选择',
  `create_by`   BIGINT       NOT NULL DEFAULT 0                   COMMENT '创建人用户ID',
  `create_time` DATETIME     NOT NULL                             COMMENT '创建时间',
  `update_by`   BIGINT       NULL     DEFAULT NULL                COMMENT '最后修改人用户ID',
  `update_time` DATETIME     NULL     DEFAULT NULL                COMMENT '最后修改时间',
  `del_flag`    CHAR(1)      NOT NULL DEFAULT '0'                 COMMENT '删除标记：0=正常、2=已删除',
  PRIMARY KEY (`dept_id`),
  UNIQUE KEY `uk_tenant_parent_name` (`tenant_id`, `parent_id`, `dept_name`, `del_flag`) COMMENT '租户内同父级部门名称唯一',
  KEY `idx_tenant_ancestors` (`tenant_id`, `ancestors`)           COMMENT '本部门及以下（data_scope=4）快速匹配',
  KEY `idx_tenant_parent` (`tenant_id`, `parent_id`, `order_num`) COMMENT '按父级+排序组装部门树'
) ENGINE=InnoDB AUTO_INCREMENT=1001 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC
  COMMENT='部门表；租户内部门树，数据权限载体';

-- =====================================================================================
-- 6. sys_user_role  用户-角色关联表
-- =====================================================================================
-- 说明：全量覆盖式维护（PRD F-26），不保留 update_* 字段（字典 §7 + §1.3 允许关联表省略）。
--       del_flag 为必需（见文件头一致性声明第 4 条）。
--       写入策略为"复活式写入"（tech-spec §12.2 规则 3）：存在 (t,u,r,2) 则 UPDATE 回 0，否则 INSERT。
-- 唯一索引：uk_tenant_user_role (tenant_id, user_id, role_id, del_flag)
-- =====================================================================================
DROP TABLE IF EXISTS `sys_user_role`;
CREATE TABLE `sys_user_role` (
  `tenant_id`   BIGINT   NOT NULL                                COMMENT '所属租户ID；必须 = 用户 tenant_id = 角色 tenant_id',
  `user_id`     BIGINT   NOT NULL                                COMMENT '用户ID',
  `role_id`     BIGINT   NOT NULL                                COMMENT '角色ID',
  `create_by`   BIGINT   NOT NULL DEFAULT 0                      COMMENT '创建人用户ID',
  `create_time` DATETIME NOT NULL                                COMMENT '创建时间',
  `del_flag`    CHAR(1)  NOT NULL DEFAULT '0'                    COMMENT '删除标记：0=正常、2=已删除',
  UNIQUE KEY `uk_tenant_user_role` (`tenant_id`, `user_id`, `role_id`, `del_flag`) COMMENT '租户内用户-角色唯一（含 del_flag，支持撤销后重新授权）',
  KEY `idx_tenant_user` (`tenant_id`, `user_id`)                 COMMENT '按用户查角色',
  KEY `idx_tenant_role` (`tenant_id`, `role_id`)                 COMMENT '按角色查用户（权限失效时取受影响用户）'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC
  COMMENT='用户-角色关联表；全量覆盖式维护';

-- =====================================================================================
-- 7. sys_role_menu  角色-菜单关联表
-- =====================================================================================
-- 说明：全量覆盖式维护（PRD F-33），保存时自动补齐祖先链。
-- 唯一索引：uk_tenant_role_menu (tenant_id, role_id, menu_id, del_flag)
-- =====================================================================================
DROP TABLE IF EXISTS `sys_role_menu`;
CREATE TABLE `sys_role_menu` (
  `tenant_id`   BIGINT   NOT NULL                                COMMENT '所属租户ID；必须 = 角色 tenant_id = 菜单 tenant_id',
  `role_id`     BIGINT   NOT NULL                                COMMENT '角色ID',
  `menu_id`     BIGINT   NOT NULL                                COMMENT '菜单ID',
  `create_by`   BIGINT   NOT NULL DEFAULT 0                      COMMENT '创建人用户ID',
  `create_time` DATETIME NOT NULL                                COMMENT '创建时间',
  `del_flag`    CHAR(1)  NOT NULL DEFAULT '0'                    COMMENT '删除标记：0=正常、2=已删除',
  UNIQUE KEY `uk_tenant_role_menu` (`tenant_id`, `role_id`, `menu_id`, `del_flag`) COMMENT '租户内角色-菜单唯一（含 del_flag）',
  KEY `idx_tenant_role` (`tenant_id`, `role_id`)                 COMMENT '按角色查授权菜单',
  KEY `idx_tenant_menu` (`tenant_id`, `menu_id`)                 COMMENT '按菜单查引用角色（权限码变更时失效缓存）'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC
  COMMENT='角色-菜单关联表；全量覆盖式维护';

-- =====================================================================================
-- 8. sys_role_dept  角色-部门关联表
-- =====================================================================================
-- 说明：仅当角色 data_scope='2'（自定义部门）时有数据；切换为其它范围时服务端清空（PRD F-34）。
-- 唯一索引：uk_tenant_role_dept (tenant_id, role_id, dept_id, del_flag)
-- =====================================================================================
DROP TABLE IF EXISTS `sys_role_dept`;
CREATE TABLE `sys_role_dept` (
  `tenant_id`   BIGINT   NOT NULL                                COMMENT '所属租户ID；必须 = 角色 tenant_id = 部门 tenant_id',
  `role_id`     BIGINT   NOT NULL                                COMMENT '角色ID',
  `dept_id`     BIGINT   NOT NULL                                COMMENT '部门ID',
  `create_by`   BIGINT   NOT NULL DEFAULT 0                      COMMENT '创建人用户ID',
  `create_time` DATETIME NOT NULL                                COMMENT '创建时间',
  `del_flag`    CHAR(1)  NOT NULL DEFAULT '0'                    COMMENT '删除标记：0=正常、2=已删除',
  UNIQUE KEY `uk_tenant_role_dept` (`tenant_id`, `role_id`, `dept_id`, `del_flag`) COMMENT '租户内角色-部门唯一（含 del_flag）',
  KEY `idx_tenant_role` (`tenant_id`, `role_id`)                 COMMENT '按角色查自定义部门集合',
  KEY `idx_tenant_dept` (`tenant_id`, `dept_id`)                 COMMENT '按部门查引用角色'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC
  COMMENT='角色-部门关联表；仅 data_scope=2 使用';

-- =====================================================================================
-- 9. sys_login_log  登录日志表
-- =====================================================================================
-- 用途：记录每次登录尝试（成功与失败都记），PRD F-50。
-- 例外：流水表，只增不改，无 update_by / update_time / del_flag（字典 §10）。
-- 租户：登录成功取用户租户；失败且无法识别租户时填 0 并在 msg 标注"租户未识别"。
-- =====================================================================================
DROP TABLE IF EXISTS `sys_login_log`;
CREATE TABLE `sys_login_log` (
  `info_id`        BIGINT       NOT NULL AUTO_INCREMENT          COMMENT '日志ID（主键）',
  `tenant_id`      BIGINT       NOT NULL                         COMMENT '所属租户ID；无法识别租户时填0',
  `username`       VARCHAR(30)  NOT NULL                         COMMENT '登录账号（原文）',
  `ipaddr`         VARCHAR(50)  NOT NULL                         COMMENT '登录IP（支持 IPv4/IPv6）',
  `login_location` VARCHAR(100) NULL     DEFAULT NULL            COMMENT '登录地点；无外网环境填"未知"',
  `browser`        VARCHAR(50)  NULL     DEFAULT NULL            COMMENT '浏览器；无法解析填"未知"',
  `os`             VARCHAR(50)  NULL     DEFAULT NULL            COMMENT '操作系统；无法解析填"未知"',
  `status`         CHAR(1)      NOT NULL                         COMMENT '登录结果：0=成功、1=失败',
  `msg`            VARCHAR(255) NOT NULL                         COMMENT '提示信息；成功填"登录成功"，失败填 错误码+文案（如 A0233 账号或密码错误）',
  `login_time`     DATETIME     NOT NULL                         COMMENT '登录时间（服务端时间）',
  PRIMARY KEY (`info_id`),
  KEY `idx_tenant_time` (`tenant_id`, `login_time`)              COMMENT '租户内按时间范围查询（默认最近7天，跨度<=90天）',
  KEY `idx_tenant_username` (`tenant_id`, `username`)            COMMENT '租户内按账号查询'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC
  COMMENT='登录日志表；流水表，只增不改';

-- =====================================================================================
-- 10. sys_oper_log  操作日志表
-- =====================================================================================
-- 用途：AOP 注解采集的关键写操作审计，PRD F-51。
-- 例外：流水表，只增不改，无 update_by / update_time / del_flag（字典 §11）。
-- 保留期：约定 180 天，本期不做自动清理（D-10）。
-- =====================================================================================
DROP TABLE IF EXISTS `sys_oper_log`;
CREATE TABLE `sys_oper_log` (
  `oper_id`        BIGINT        NOT NULL AUTO_INCREMENT         COMMENT '日志ID（主键）',
  `tenant_id`      BIGINT        NOT NULL                        COMMENT '所属租户ID；取 currentTenantId',
  `title`          VARCHAR(50)   NOT NULL                        COMMENT '模块标题（如"用户管理"）',
  `business_type`  CHAR(1)       NOT NULL                        COMMENT '业务类型：0=其它、1=新增、2=修改、3=删除、4=授权、5=启停、6=强制下线',
  `method`         VARCHAR(200)  NOT NULL                        COMMENT '方法全名（类名#方法名）',
  `request_method` VARCHAR(10)   NOT NULL                        COMMENT '请求方式：GET/POST/PUT/DELETE',
  `oper_name`      VARCHAR(30)   NOT NULL                        COMMENT '操作人账号（取会话用户名）',
  `dept_name`      VARCHAR(30)   NULL     DEFAULT NULL           COMMENT '操作人部门名称快照',
  `oper_url`       VARCHAR(255)  NOT NULL                        COMMENT '请求URL（不含敏感 query 值）',
  `oper_ip`        VARCHAR(50)   NOT NULL                        COMMENT '操作IP（支持 IPv4/IPv6）',
  `oper_param`     VARCHAR(2000) NULL     DEFAULT NULL           COMMENT '入参摘要；截断至2000字符；password/oldPassword/newPassword 等字段脱敏为 ***',
  `json_result`    VARCHAR(2000) NULL     DEFAULT NULL           COMMENT '出参摘要；截断至2000字符',
  `status`         CHAR(1)       NOT NULL                        COMMENT '操作结果：0=正常、1=异常',
  `error_msg`      VARCHAR(2000) NULL     DEFAULT NULL           COMMENT '异常信息；status=1 时填错误码+摘要',
  `cost_time`      BIGINT        NOT NULL DEFAULT 0              COMMENT '耗时（毫秒）',
  `oper_time`      DATETIME      NOT NULL                        COMMENT '操作时间（服务端时间）',
  PRIMARY KEY (`oper_id`),
  KEY `idx_tenant_time` (`tenant_id`, `oper_time`)               COMMENT '租户内按时间范围查询',
  KEY `idx_tenant_oper_name` (`tenant_id`, `oper_name`)          COMMENT '租户内按操作人查询',
  KEY `idx_tenant_business` (`tenant_id`, `business_type`)       COMMENT '租户内按业务类型查询'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC
  COMMENT='操作日志表；流水表，只增不改';

-- =====================================================================================
-- 11. demo_product  示例商品表（接入示例，PRD F-63）
-- =====================================================================================
-- 用途：证明"新增 1 个 Maven 模块 + 1 张业务表，零改动权限内核即可获得
--       租户隔离 + 按钮权限 + 数据范围过滤 + 读写分离路由"。
-- 约束：必须含 tenant_id 与 5 个审计字段；唯一索引 uk_tenant_product_code (tenant_id, product_code, del_flag)。
-- 字段说明：data-dictionary.md §12.5 把完整字段字典交由 G3 的 demo 模块定义，此处为 G2 定稿版本。
-- 数据范围演示：dept_id 支撑 data_scope=2/3/4，create_by 支撑 data_scope=5。
-- =====================================================================================
DROP TABLE IF EXISTS `demo_product`;
CREATE TABLE `demo_product` (
  `product_id`   BIGINT        NOT NULL AUTO_INCREMENT           COMMENT '商品ID（主键）',
  `tenant_id`    BIGINT        NOT NULL                          COMMENT '所属租户ID；由租户上下文自动填充，禁止请求体传入',
  `product_code` VARCHAR(30)   NOT NULL                          COMMENT '商品编码，租户内唯一，长度3-30',
  `product_name` VARCHAR(100)  NOT NULL                          COMMENT '商品名称，长度2-100',
  `dept_id`      BIGINT        NULL     DEFAULT NULL             COMMENT '归属部门ID；数据权限 data_scope=2/3/4 的判定列',
  `price`        DECIMAL(12,2) NOT NULL DEFAULT 0.00             COMMENT '单价（元），两位小数，>=0',
  `stock`        INT           NOT NULL DEFAULT 0                COMMENT '库存数量，>=0',
  `status`       CHAR(1)       NOT NULL DEFAULT '0'              COMMENT '商品状态：0=上架、1=下架',
  `remark`       VARCHAR(500)  NULL     DEFAULT NULL             COMMENT '备注，长度<=500',
  `create_by`    BIGINT        NOT NULL DEFAULT 0                COMMENT '创建人用户ID；数据权限 data_scope=5 的判定列',
  `create_time`  DATETIME      NOT NULL                          COMMENT '创建时间',
  `update_by`    BIGINT        NULL     DEFAULT NULL             COMMENT '最后修改人用户ID',
  `update_time`  DATETIME      NULL     DEFAULT NULL             COMMENT '最后修改时间',
  `del_flag`     CHAR(1)       NOT NULL DEFAULT '0'              COMMENT '删除标记：0=正常、2=已删除',
  PRIMARY KEY (`product_id`),
  UNIQUE KEY `uk_tenant_product_code` (`tenant_id`, `product_code`, `del_flag`) COMMENT '租户内商品编码唯一',
  KEY `idx_tenant_dept` (`tenant_id`, `dept_id`)                 COMMENT '数据权限：部门维度过滤',
  KEY `idx_tenant_create_by` (`tenant_id`, `create_by`)          COMMENT '数据权限：仅本人（data_scope=5）过滤',
  KEY `idx_tenant_status` (`tenant_id`, `status`)                COMMENT '租户内按状态筛选'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC
  COMMENT='示例商品表；新模块接入零改动权限内核的证明（PRD F-63）';

-- =====================================================================================
-- 12. sys_dict_type  字典类型表（PRD F-64，P2；Lead 裁决 D-14 新增）
-- =====================================================================================
-- 用途：维护字典类型，供前端下拉选项的"类型"维度使用。
-- 唯一索引：uk_tenant_dict_type (tenant_id, dict_type, del_flag)
-- 逻辑删除：del_flag='2' 时 dict_type / dict_name 由框架改写为带 _d{pk} 后缀。
-- =====================================================================================
DROP TABLE IF EXISTS `sys_dict_type`;
CREATE TABLE `sys_dict_type` (
  `dict_type_id` BIGINT       NOT NULL AUTO_INCREMENT              COMMENT '字典类型ID（主键）',
  `tenant_id`    BIGINT       NOT NULL                             COMMENT '所属租户ID；新增后不可修改',
  `dict_type`    VARCHAR(100) NOT NULL                             COMMENT '字典类型编码，租户内唯一，格式 ^[a-z][a-z0-9_]*$，创建后不可修改',
  `dict_name`    VARCHAR(100) NOT NULL                             COMMENT '字典类型名称，长度2-100',
  `status`       CHAR(1)      NOT NULL DEFAULT '0'                 COMMENT '状态：0=启用、1=停用；停用后前端下拉不再返回其字典项',
  `remark`       VARCHAR(500) NULL     DEFAULT NULL                COMMENT '备注，长度<=500',
  `create_by`    BIGINT       NOT NULL DEFAULT 0                   COMMENT '创建人用户ID',
  `create_time`  DATETIME     NOT NULL                             COMMENT '创建时间',
  `update_by`    BIGINT       NULL     DEFAULT NULL                COMMENT '最后修改人用户ID',
  `update_time`  DATETIME     NULL     DEFAULT NULL                COMMENT '最后修改时间',
  `del_flag`     CHAR(1)      NOT NULL DEFAULT '0'                 COMMENT '删除标记：0=正常、2=已删除',
  PRIMARY KEY (`dict_type_id`),
  UNIQUE KEY `uk_tenant_dict_type` (`tenant_id`, `dict_type`, `del_flag`) COMMENT '租户内字典类型唯一',
  KEY `idx_tenant_status` (`tenant_id`, `status`)                  COMMENT '租户内按状态筛选'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC
  COMMENT='字典类型表；供前端下拉选项使用（PRD F-64）';

-- =====================================================================================
-- 13. sys_dict_data  字典项表（PRD F-64，P2；Lead 裁决 D-14 新增）
-- =====================================================================================
-- 用途：维护某个字典类型下的字典项（label/value）。
-- 唯一索引：uk_tenant_dict_value (tenant_id, dict_type, dict_value, del_flag)
-- =====================================================================================
DROP TABLE IF EXISTS `sys_dict_data`;
CREATE TABLE `sys_dict_data` (
  `dict_data_id` BIGINT       NOT NULL AUTO_INCREMENT              COMMENT '字典项ID（主键）',
  `tenant_id`    BIGINT       NOT NULL                             COMMENT '所属租户ID；新增后不可修改',
  `dict_type`    VARCHAR(100) NOT NULL                             COMMENT '所属字典类型编码；必须已存在于 sys_dict_type',
  `dict_label`   VARCHAR(100) NOT NULL                             COMMENT '字典项标签（前端展示文案）',
  `dict_value`   VARCHAR(100) NOT NULL                             COMMENT '字典项值（同类型内唯一）',
  `sort`         INT          NOT NULL DEFAULT 0                   COMMENT '显示顺序（升序）',
  `status`       CHAR(1)      NOT NULL DEFAULT '0'                 COMMENT '状态：0=启用、1=停用；停用后不出现在下拉中',
  `remark`       VARCHAR(500) NULL     DEFAULT NULL                COMMENT '备注，长度<=500',
  `create_by`    BIGINT       NOT NULL DEFAULT 0                   COMMENT '创建人用户ID',
  `create_time`  DATETIME     NOT NULL                             COMMENT '创建时间',
  `update_by`    BIGINT       NULL     DEFAULT NULL                COMMENT '最后修改人用户ID',
  `update_time`  DATETIME     NULL     DEFAULT NULL                COMMENT '最后修改时间',
  `del_flag`     CHAR(1)      NOT NULL DEFAULT '0'                 COMMENT '删除标记：0=正常、2=已删除',
  PRIMARY KEY (`dict_data_id`),
  UNIQUE KEY `uk_tenant_dict_value` (`tenant_id`, `dict_type`, `dict_value`, `del_flag`) COMMENT '租户内同类型字典值唯一',
  KEY `idx_tenant_type` (`tenant_id`, `dict_type`, `sort`)         COMMENT '按类型+排序取字典项（前端下拉）'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC
  COMMENT='字典项表；单表维护 + 前端下拉，不做缓存与批量导入（P2 下限）';

-- =====================================================================================
-- 14. sys_oss_config  对象存储配置表（文件管理）
-- =====================================================================================
-- 用途：租户内维护 S3/MinIO 或本机（endpoint=local）存储连接信息；service_name 租户内唯一。
-- 唯一索引：uk_tenant_oss_service (tenant_id, service_name, del_flag)
-- =====================================================================================
DROP TABLE IF EXISTS `sys_oss_config`;
CREATE TABLE `sys_oss_config` (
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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC
  COMMENT='对象存储配置表；租户内按服务商唯一';

-- =====================================================================================
-- 15. sys_oss  已上传文件元数据表（文件管理）
-- =====================================================================================
-- 用途：记录上传文件的元数据；二进制存于配置对应的对象存储或本机目录。
-- =====================================================================================
DROP TABLE IF EXISTS `sys_oss`;
CREATE TABLE `sys_oss` (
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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC
  COMMENT='已上传文件元数据表';

SET FOREIGN_KEY_CHECKS = 1;

-- =====================================================================================
-- 索引自检（执行后可用以下语句核对：唯一索引是否全部以 tenant_id 为最左前缀）
-- =====================================================================================
-- SELECT TABLE_NAME, INDEX_NAME, GROUP_CONCAT(COLUMN_NAME ORDER BY SEQ_IN_INDEX) AS cols, NON_UNIQUE
-- FROM information_schema.STATISTICS
-- WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME LIKE 'sys\_%' OR TABLE_NAME LIKE 'demo\_%'
-- GROUP BY TABLE_NAME, INDEX_NAME, NON_UNIQUE
-- ORDER BY TABLE_NAME, NON_UNIQUE, INDEX_NAME;
--
-- 期望结果（唯一索引，NON_UNIQUE=0）：
--   sys_tenant      uk_tenant_code            -> tenant_code
--   sys_tenant      uk_tenant_name            -> tenant_name
--   sys_user        uk_tenant_username        -> tenant_id,username,del_flag
--   sys_role        uk_tenant_role_key        -> tenant_id,role_key,del_flag
--   sys_role        uk_tenant_role_name       -> tenant_id,role_name,del_flag
--   sys_menu        uk_tenant_parent_name     -> tenant_id,parent_id,menu_name
--   sys_dept        uk_tenant_parent_name     -> tenant_id,parent_id,dept_name,del_flag
--   sys_user_role   uk_tenant_user_role       -> tenant_id,user_id,role_id,del_flag
--   sys_role_menu   uk_tenant_role_menu       -> tenant_id,role_id,menu_id,del_flag
--   sys_role_dept   uk_tenant_role_dept       -> tenant_id,role_id,dept_id,del_flag
--   demo_product    uk_tenant_product_code    -> tenant_id,product_code,del_flag
--   sys_dict_type   uk_tenant_dict_type       -> tenant_id,dict_type,del_flag
--   sys_dict_data   uk_tenant_dict_value      -> tenant_id,dict_type,dict_value,del_flag
--   sys_oss_config  uk_tenant_oss_service     -> tenant_id,service_name,del_flag
--   （sys_login_log / sys_oper_log 为流水表，无唯一索引；主键 PRIMARY 不计入业务唯一索引）
-- =====================================================================================
-- 变更记录
--   v1.0 2026-12-09 G2 首次产出：10 张 sys_ 表 + demo_product
--   v1.1 2026-12-09 G3 回写（依据 CR-01 / Lead 裁决 D-14）：新增 sys_dict_type、sys_dict_data，
--        sys_ 表 10 -> 12，支撑 PRD F-64（P2）交付
--   v1.2 2026-12-15 新增 sys_oss_config、sys_oss（文件管理/OSS）
-- =====================================================================================
-- END OF FILE
-- =====================================================================================

USE `mtrbac`;
-- =====================================================================================
--  多租户 RBAC 通用框架（mtrbac）— 平台初始化数据
-- =====================================================================================
-- --- 3) mtrbac 平台种子数据 -----------------------------------------------------------
--  平台租户、admin、角色、菜单（含 OSS）、模板授权、OSS 服务商字典
--  可重复执行: 是（全部使用 INSERT ... ON DUPLICATE KEY UPDATE，不做任何 DELETE/TRUNCATE）
-- =====================================================================================
--  【内容清单】
--    1. 平台租户（tenant_id = 0，tenant_code = platform）
--    2. 超级管理员 admin（user_id = 1，BCrypt 密文，明文口令见下方说明）
--    3. 4 个默认角色（super_admin / tenant_admin / tenant_user / auditor，tenant_id = 0）
--    4. 平台模板菜单（tenant_id = 0，含文件管理 1650~1666）
--    5. 模板角色授权（super_admin 覆盖 1000~1913 与 1650~1666）
--    6. OSS 服务商字典 oss_service_provider（平台租户）
--    6. admin 的角色绑定（sys_user_role 1 行）
-- =====================================================================================
--  【幂等策略说明】
--    · 一律 INSERT ... ON DUPLICATE KEY UPDATE，冲突键为主键或唯一索引；
--    · 不使用 DELETE / TRUNCATE / REPLACE：
--        - TRUNCATE 会重置 AUTO_INCREMENT 并抹掉已开通租户的数据，属于破坏性操作；
--        - REPLACE 会先删后插，导致 create_time 被刷新、且会级联触发唯一索引变更；
--    · 重复执行结果：上述 6 张表的行数不变，仅 create_time 等字段被刷新为当前时间；
--    · 租户副本（tenant_id > 0 的菜单/角色）不受本脚本影响（脚本只操作 tenant_id = 0）。
--  【MySQL 8 语法说明】
--    · ON DUPLICATE KEY UPDATE 中的 VALUES(col) 在 8.0.20+ 标记为 deprecated 但仍可用；
--      为兼容 8.0.x 全系列，本脚本使用 VALUES() 形式（不使用 8.0.19+ 的 AS new 别名语法）。
-- =====================================================================================

SET NAMES utf8mb4;

-- -------------------------------------------------------------------------------------
-- 【关键】允许向 AUTO_INCREMENT 列显式插入 0
--   MySQL 默认把 0 视为"请生成下一个自增值"，会让平台租户拿到 tenant_id=1 而不是 0。
--   必须临时开启 NO_AUTO_VALUE_ON_ZERO，脚本末尾恢复原 sql_mode。
-- -------------------------------------------------------------------------------------
SET @OLD_SQL_MODE = @@SESSION.sql_mode;
SET SESSION sql_mode = CONCAT(@@SESSION.sql_mode, ',NO_AUTO_VALUE_ON_ZERO');

-- =====================================================================================
-- 1. 平台租户（data-dictionary.md §12.1）
-- =====================================================================================
INSERT INTO `sys_tenant`
  (`tenant_id`, `tenant_code`, `tenant_name`, `contact_person`, `contact_phone`, `contact_email`,
   `status`, `remark`, `ext_json`, `create_by`, `create_time`, `update_by`, `update_time`, `del_flag`)
VALUES
  (0, 'platform', '平台租户', NULL, NULL, NULL,
   '0', '系统内置平台租户，不可停用/删除', NULL, 0, NOW(), NULL, NULL, '0')
ON DUPLICATE KEY UPDATE
  `tenant_code` = VALUES(`tenant_code`),
  `tenant_name` = VALUES(`tenant_name`),
  `status`      = '0',
  `remark`      = VALUES(`remark`),
  `del_flag`    = '0';

-- =====================================================================================
-- 2. 超级管理员 admin（data-dictionary.md §12.2）
-- -------------------------------------------------------------------------------------
-- 【明文口令】admin123
-- 【密文】$2a$10$7JB720yubVSZvUI0rEqK/.VqGOZTH.ulu33dHOiBE8ByOhJIrdAu2
--   · 算法：BCrypt，cost=10，$2a$ 前缀（spring-security-crypto 的 BCryptPasswordEncoder 默认输出）
--   · 该值是一个公开的、已知对应明文 "admin123" 的 BCrypt 摘要（RuoYi 生态默认口令）。
-- 【必须验证】G3 第一天用下面的断言确认密文与明文匹配，不匹配则重新生成后替换本行：
--     assertTrue(new BCryptPasswordEncoder().matches(
--         "admin123",
--         "$2a$10$7JB720yubVSZvUI0rEqK/.VqGOZTH.ulu33dHOiBE8ByOhJIrdAu2"));
--   重新生成的方式（离线可用，无需联网）：
--     System.out.println(new BCryptPasswordEncoder(10).encode("admin123"));
--   把输出粘回本脚本的 `password` 列即可（BCrypt 每次加盐不同，任意一个合法摘要都可用）。
-- 【部署要求】上线后必须立即通过 F-16 修改 admin 密码；本文档与脚本中的明文口令仅用于本地开发。
-- 【口令合规】"admin123" = 8 位，含字母与数字，满足 PRD F-25 的复杂度规则。
-- =====================================================================================
INSERT INTO `sys_user`
  (`user_id`, `tenant_id`, `dept_id`, `username`, `nickname`, `password`, `email`, `phone`, `gender`,
   `avatar`, `status`, `login_ip`, `login_time`, `remark`, `create_by`, `create_time`, `update_by`, `update_time`, `del_flag`)
VALUES
  (1, 0, NULL, 'admin', '超级管理员',
   '$2a$10$7JB720yubVSZvUI0rEqK/.VqGOZTH.ulu33dHOiBE8ByOhJIrdAu2',
   NULL, NULL, '0', NULL, '0', NULL, NULL,
   '系统内置超级管理员，不可停用/删除，密码须部署后立即修改',
   0, NOW(), NULL, NULL, '0')
ON DUPLICATE KEY UPDATE
  `username` = VALUES(`username`),
  `nickname` = VALUES(`nickname`),
  `password` = VALUES(`password`),
  `status`   = '0',
  `del_flag` = '0';

-- =====================================================================================
-- 3. 4 个默认角色（data-dictionary.md §12.3）
-- =====================================================================================
INSERT INTO `sys_role`
  (`role_id`, `tenant_id`, `role_name`, `role_key`, `role_sort`, `data_scope`, `status`, `remark`,
   `create_by`, `create_time`, `update_by`, `update_time`, `del_flag`)
VALUES
  (1, 0, '平台超级管理员',   'super_admin',  1, '1', '0', '内置角色，不可删除/停用；权限集合短路为全集', 0, NOW(), NULL, NULL, '0'),
  (2, 0, '租户管理员（模板）', 'tenant_admin', 2, '1', '0', '新建租户时复制为 tenant_id=<新租户ID>',       0, NOW(), NULL, NULL, '0'),
  (3, 0, '普通用户（模板）',   'tenant_user',  3, '5', '0', '新建租户时复制为 tenant_id=<新租户ID>',       0, NOW(), NULL, NULL, '0'),
  (4, 0, '审计员（模板）',     'auditor',      4, '5', '0', '新建租户时复制为 tenant_id=<新租户ID>；只读审计', 0, NOW(), NULL, NULL, '0')
ON DUPLICATE KEY UPDATE
  `role_name`  = VALUES(`role_name`),
  `role_key`   = VALUES(`role_key`),
  `role_sort`  = VALUES(`role_sort`),
  `data_scope` = VALUES(`data_scope`),
  `status`     = '0',
  `remark`     = VALUES(`remark`),
  `del_flag`   = '0';

-- =====================================================================================
-- 4. 48 条默认菜单树（data-dictionary.md §12.4，逐条照抄）
-- -------------------------------------------------------------------------------------
-- 统计：目录/菜单(M/C) 14 条 + 按钮(F) 34 条 = 48 条
--       其中带 perms 的节点 45 个（11 个 C 节点的 list/query 码 + 34 个 F 节点的按钮码）
--       = permission-model.md §3.3 的 45 个权限码（0 新增、0 遗漏）
-- menu_id 规划：模板固定 1000-1913；租户副本由 AUTO_INCREMENT 生成，起点 10000（见 db-schema.sql）。
-- =====================================================================================
INSERT INTO `sys_menu`
  (`menu_id`, `tenant_id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `perms`,
   `icon`, `order_num`, `visible`, `status`, `remark`, `create_by`, `create_time`, `update_by`, `update_time`, `del_flag`)
VALUES
  -- ---------- 一级：系统管理 ----------
  (1000, 0,    0, '系统管理',   'M', '/system',  NULL,                     NULL,                      'Setting',        1, '0', '0', '系统管理目录', 0, NOW(), NULL, NULL, '0'),
  -- ---------- 租户管理（1100 + 7 按钮） ----------
  (1100, 0, 1000, '租户管理',   'C', 'tenant',   'system/tenant/index',    'system:tenant:list',      'OfficeBuilding', 1, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1101, 0, 1100, '租户查询',   'F', NULL,       NULL,                     'system:tenant:query',     NULL,             1, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1102, 0, 1100, '租户新增',   'F', NULL,       NULL,                     'system:tenant:add',       NULL,             2, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1103, 0, 1100, '租户编辑',   'F', NULL,       NULL,                     'system:tenant:edit',      NULL,             3, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1104, 0, 1100, '租户启停',   'F', NULL,       NULL,                     'system:tenant:status',    NULL,             4, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1105, 0, 1100, '租户删除',   'F', NULL,       NULL,                     'system:tenant:remove',    NULL,             5, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1106, 0, 1100, '参数配置',   'F', NULL,       NULL,                     'system:tenant:config',    NULL,             6, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1107, 0, 1100, '租户切换',   'F', NULL,       NULL,                     'system:tenant:switch',    NULL,             7, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  -- ---------- 用户管理（1200 + 7 按钮） ----------
  (1200, 0, 1000, '用户管理',   'C', 'user',     'system/user/index',      'system:user:list',        'User',           2, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1201, 0, 1200, '用户查询',   'F', NULL,       NULL,                     'system:user:query',       NULL,             1, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1202, 0, 1200, '用户新增',   'F', NULL,       NULL,                     'system:user:add',         NULL,             2, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1203, 0, 1200, '用户编辑',   'F', NULL,       NULL,                     'system:user:edit',        NULL,             3, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1204, 0, 1200, '用户启停',   'F', NULL,       NULL,                     'system:user:status',      NULL,             4, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1205, 0, 1200, '重置密码',   'F', NULL,       NULL,                     'system:user:resetPwd',    NULL,             5, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1206, 0, 1200, '分配角色',   'F', NULL,       NULL,                     'system:user:assignRole',  NULL,             6, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1207, 0, 1200, '用户删除',   'F', NULL,       NULL,                     'system:user:remove',      NULL,             7, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  -- ---------- 角色管理（1300 + 6 按钮） ----------
  (1300, 0, 1000, '角色管理',   'C', 'role',     'system/role/index',      'system:role:list',        'UserFilled',     3, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1301, 0, 1300, '角色新增',   'F', NULL,       NULL,                     'system:role:add',         NULL,             1, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1302, 0, 1300, '角色编辑',   'F', NULL,       NULL,                     'system:role:edit',        NULL,             2, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1303, 0, 1300, '角色启停',   'F', NULL,       NULL,                     'system:role:status',      NULL,             3, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1304, 0, 1300, '角色删除',   'F', NULL,       NULL,                     'system:role:remove',      NULL,             4, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1305, 0, 1300, '菜单授权',   'F', NULL,       NULL,                     'system:role:assignMenu',  NULL,             5, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1306, 0, 1300, '数据范围',   'F', NULL,       NULL,                     'system:role:dataScope',   NULL,             6, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  -- ---------- 菜单管理（1400 + 3 按钮） ----------
  (1400, 0, 1000, '菜单管理',   'C', 'menu',     'system/menu/index',      'system:menu:list',        'Menu',           4, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1401, 0, 1400, '菜单新增',   'F', NULL,       NULL,                     'system:menu:add',         NULL,             1, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1402, 0, 1400, '菜单编辑',   'F', NULL,       NULL,                     'system:menu:edit',        NULL,             2, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1403, 0, 1400, '菜单删除',   'F', NULL,       NULL,                     'system:menu:remove',      NULL,             3, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  -- ---------- 部门管理（1500 + 3 按钮） ----------
  (1500, 0, 1000, '部门管理',   'C', 'dept',     'system/dept/index',      'system:dept:list',        'OfficeBuilding', 5, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1501, 0, 1500, '部门新增',   'F', NULL,       NULL,                     'system:dept:add',         NULL,             1, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1502, 0, 1500, '部门编辑',   'F', NULL,       NULL,                     'system:dept:edit',        NULL,             2, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1503, 0, 1500, '部门删除',   'F', NULL,       NULL,                     'system:dept:remove',      NULL,             3, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  -- ---------- 字典管理（1600 + 3 按钮，P2） ----------
  (1600, 0, 1000, '字典管理',   'C', 'dict',     'system/dict/index',      'system:dict:list',        'Collection',     6, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1601, 0, 1600, '字典新增',   'F', NULL,       NULL,                     'system:dict:add',         NULL,             1, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1602, 0, 1600, '字典编辑',   'F', NULL,       NULL,                     'system:dict:edit',        NULL,             2, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1603, 0, 1600, '字典删除',   'F', NULL,       NULL,                     'system:dict:remove',      NULL,             3, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  -- ---------- 系统设置（1640 + 1 按钮） ----------
  (1640, 0, 1000, '系统设置',   'C', 'settings', 'system/settings/index',  'system:settings:list',    'Tools',          7, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1641, 0, 1640, '系统设置保存', 'F', NULL,       NULL,                     'system:settings:edit',    NULL,             1, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  -- ---------- 文件管理（1650~1666） ----------
  (1650, 0, 1000, '文件管理',     'C', 'oss',      'system/oss/index',       'system:oss:list',         'Folder',         8, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1651, 0, 1650, '文件查询',     'F', NULL,       NULL,                     'system:oss:query',        NULL,             1, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1652, 0, 1650, '文件上传',     'F', NULL,       NULL,                     'system:oss:upload',       NULL,             2, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1653, 0, 1650, '文件下载',     'F', NULL,       NULL,                     'system:oss:download',     NULL,             3, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1654, 0, 1650, '文件删除',     'F', NULL,       NULL,                     'system:oss:remove',       NULL,             4, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1655, 0, 1650, '配置管理入口', 'F', NULL,       NULL,                     'system:oss:config',       NULL,             5, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1660, 0, 1650, '存储配置',     'C', 'config',   'system/oss/config/index','system:oss:config:list',  'Setting',        1, '1', '0', '隐藏菜单', 0, NOW(), NULL, NULL, '0'),
  (1661, 0, 1660, '配置查询',     'F', NULL,       NULL,                     'system:oss:config:query', NULL,             1, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1662, 0, 1660, '配置新增',     'F', NULL,       NULL,                     'system:oss:config:add',   NULL,             2, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1663, 0, 1660, '配置编辑',     'F', NULL,       NULL,                     'system:oss:config:edit',  NULL,             3, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1664, 0, 1660, '配置删除',     'F', NULL,       NULL,                     'system:oss:config:remove',NULL,             4, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1665, 0, 1660, '配置测试',     'F', NULL,       NULL,                     'system:oss:config:test',  NULL,             5, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1666, 0, 1660, '创建桶',       'F', NULL,       NULL,                     'system:oss:config:createBucket', NULL,      6, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  -- ---------- 一级：系统监控 ----------
  (1700, 0,    0, '系统监控',   'M', '/monitor', NULL,                     NULL,                      'Monitor',        2, '0', '0', '系统监控目录', 0, NOW(), NULL, NULL, '0'),
  -- ---------- 在线会话（1710 + 1 按钮） ----------
  (1710, 0, 1700, '在线会话',   'C', 'session',  'monitor/session/index',  'monitor:session:list',    'Connection',     1, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1711, 0, 1710, '强制下线',   'F', NULL,       NULL,                     'monitor:session:forceLogout', NULL,         1, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  -- ---------- 登录日志 ----------
  (1720, 0, 1700, '登录日志',   'C', 'loginlog', 'monitor/loginlog/index', 'monitor:loginlog:list',   'Document',       2, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  -- ---------- 操作日志 ----------
  (1730, 0, 1700, '操作日志',   'C', 'operlog',  'monitor/operlog/index',  'monitor:operlog:list',    'Tickets',        3, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  -- ---------- 个人中心（1800 隐藏 + 1 按钮） ----------
  (1800, 0,    0, '个人中心',   'C', 'profile',  'system/profile/index',   'system:profile:query',    'User',           3, '1', '0', '隐藏菜单：仍参与路由注册，不出现在侧边栏', 0, NOW(), NULL, NULL, '0'),
  (1801, 0, 1800, '个人资料修改', 'F', NULL,     NULL,                     'system:profile:edit',     NULL,             1, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  -- ---------- 一级：接入示例 ----------
  (1900, 0,    0, '接入示例',   'M', '/demo',    NULL,                     NULL,                      'Grid',           4, '0', '0', '新模块零改动接入示例目录', 0, NOW(), NULL, NULL, '0'),
  -- ---------- 示例商品（1910 + 3 按钮） ----------
  (1910, 0, 1900, '示例商品',   'C', 'product',  'demo/product/index',     'demo:product:list',       'Goods',          1, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1911, 0, 1910, '商品新增',   'F', NULL,       NULL,                     'demo:product:add',        NULL,             1, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1912, 0, 1910, '商品编辑',   'F', NULL,       NULL,                     'demo:product:edit',       NULL,             2, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'),
  (1913, 0, 1910, '商品删除',   'F', NULL,       NULL,                     'demo:product:remove',     NULL,             3, '0', '0', NULL, 0, NOW(), NULL, NULL, '0')
ON DUPLICATE KEY UPDATE
  `parent_id`   = VALUES(`parent_id`),
  `menu_name`   = VALUES(`menu_name`),
  `menu_type`   = VALUES(`menu_type`),
  `path`        = VALUES(`path`),
  `component`   = VALUES(`component`),
  `perms`       = VALUES(`perms`),
  `icon`        = VALUES(`icon`),
  `order_num`   = VALUES(`order_num`),
  `visible`     = VALUES(`visible`),
  `status`      = VALUES(`status`),
  `remark`      = VALUES(`remark`),
  `del_flag`    = '0';

-- =====================================================================================
-- 5. 模板角色授权（data-dictionary.md §12.3）
-- -------------------------------------------------------------------------------------
-- super_admin  : menu_id 1000-1913（含文件管理 1650-1666）
-- tenant_admin : 不含 1100 租户管理及其按钮 1101-1107；含文件管理/OSS；
--                       含 1600 字典管理 + 1601~1603，依据 Lead 裁决 D-21）→ 40 行
-- tenant_user  : 1800、1801、1900、1910（仅查看，不含 1911-1913）        → 4 行
-- auditor      : 1700、1710、1720、1730、1800、1801（不含 1711 强制下线）→ 6 行
-- 合计 98 行。
-- =====================================================================================

-- 5.1 super_admin：模板菜单全集（1000~1913，已含 1650~1666）
INSERT INTO `sys_role_menu` (`tenant_id`, `role_id`, `menu_id`, `create_by`, `create_time`, `del_flag`)
SELECT 0, 1, `menu_id`, 0, NOW(), '0'
FROM `sys_menu`
WHERE `tenant_id` = 0 AND `del_flag` = '0' AND `menu_id` BETWEEN 1000 AND 1913
ON DUPLICATE KEY UPDATE `del_flag` = '0', `create_by` = 0;

-- 5.2 tenant_admin：40 行
INSERT INTO `sys_role_menu` (`tenant_id`, `role_id`, `menu_id`, `create_by`, `create_time`, `del_flag`)
SELECT 0, 2, `menu_id`, 0, NOW(), '0'
FROM `sys_menu`
WHERE `tenant_id` = 0 AND `del_flag` = '0' AND `menu_id` IN (
  -- 系统管理目录
  1000,
  -- 用户管理 1200 + 1201~1207
  1200, 1201, 1202, 1203, 1204, 1205, 1206, 1207,
  -- 角色管理 1300 + 1301~1306
  1300, 1301, 1302, 1303, 1304, 1305, 1306,
  -- 菜单管理 1400 + 1401~1403
  1400, 1401, 1402, 1403,
  -- 部门管理 1500 + 1501~1503
  1500, 1501, 1502, 1503,
  -- 字典管理 1600 + 1601~1603（Lead 裁决 D-21：租户管理员授予字典菜单）
  1600, 1601, 1602, 1603,
  -- 系统设置 1640 + 1641
  1640, 1641,
  -- 文件管理 1650~1666
  1650, 1651, 1652, 1653, 1654, 1655, 1660, 1661, 1662, 1663, 1664, 1665, 1666,
  -- 系统监控 1700 + 在线会话 1710 + 1711 + 登录日志 1720 + 操作日志 1730
  1700, 1710, 1711, 1720, 1730,
  -- 个人中心 1800 + 1801
  1800, 1801,
  -- 接入示例 1900 + 示例商品 1910 + 1911~1913
  1900, 1910, 1911, 1912, 1913
)
ON DUPLICATE KEY UPDATE `del_flag` = '0', `create_by` = 0;

-- 5.3 tenant_user：4 行（仅查看个人中心与示例商品）
INSERT INTO `sys_role_menu` (`tenant_id`, `role_id`, `menu_id`, `create_by`, `create_time`, `del_flag`)
SELECT 0, 3, `menu_id`, 0, NOW(), '0'
FROM `sys_menu`
WHERE `tenant_id` = 0 AND `del_flag` = '0' AND `menu_id` IN (1800, 1801, 1900, 1910)
ON DUPLICATE KEY UPDATE `del_flag` = '0', `create_by` = 0;

-- 5.4 auditor：6 行（只读审计，不含 1711 强制下线）
INSERT INTO `sys_role_menu` (`tenant_id`, `role_id`, `menu_id`, `create_by`, `create_time`, `del_flag`)
SELECT 0, 4, `menu_id`, 0, NOW(), '0'
FROM `sys_menu`
WHERE `tenant_id` = 0 AND `del_flag` = '0' AND `menu_id` IN (1700, 1710, 1720, 1730, 1800, 1801)
ON DUPLICATE KEY UPDATE `del_flag` = '0', `create_by` = 0;

-- =====================================================================================
-- 6. admin 绑定 super_admin 角色（1 行）
-- =====================================================================================
INSERT INTO `sys_user_role` (`tenant_id`, `user_id`, `role_id`, `create_by`, `create_time`, `del_flag`)
VALUES (0, 1, 1, 0, NOW(), '0')
ON DUPLICATE KEY UPDATE `del_flag` = '0', `create_by` = 0;

-- =====================================================================================
-- 7. OSS 服务商字典（平台租户 tenant_id=0；新开租户由业务逻辑复制）
-- =====================================================================================
INSERT INTO `sys_dict_type` (`tenant_id`, `dict_type`, `dict_name`, `status`, `remark`, `create_by`, `create_time`, `del_flag`)
SELECT 0, 'oss_service_provider', 'OSS服务商', '0', '文件存储配置下拉', 0, NOW(), '0'
FROM DUAL
WHERE NOT EXISTS (
  SELECT 1 FROM `sys_dict_type` WHERE `tenant_id` = 0 AND `dict_type` = 'oss_service_provider' AND `del_flag` = '0'
);

INSERT INTO `sys_dict_data` (`tenant_id`, `dict_type`, `dict_label`, `dict_value`, `sort`, `status`, `create_by`, `create_time`, `del_flag`)
SELECT 0, 'oss_service_provider', v.label, v.val, v.sort, '0', 0, NOW(), '0'
FROM (
  SELECT '阿里云' AS label, 'aliyun' AS val, 1 AS sort UNION ALL
  SELECT '腾讯云', 'tencent', 2 UNION ALL
  SELECT '华为云', 'huawei', 3 UNION ALL
  SELECT '七牛云', 'qiniu', 4 UNION ALL
  SELECT 'minIO', 'minio', 5 UNION ALL
  SELECT '其他', 'other', 6
) v
WHERE NOT EXISTS (
  SELECT 1 FROM `sys_dict_data` d
  WHERE d.`tenant_id` = 0 AND d.`dict_type` = 'oss_service_provider' AND d.`dict_value` = v.val AND d.`del_flag` = '0'
);

-- =====================================================================================
-- 8. 明确不做的事（data-dictionary.md §12.5）
-- =====================================================================================
-- · 不自动创建业务部门：新建租户后部门树为空，由租户管理员自行创建。
-- · 不初始化业务数据：demo_product 只建表，不预置数据（由 F-63 冒烟时创建）。
-- · 不预置租户级参数：租户未配置时回落到平台默认值（配置文件中的默认值）。
-- · 不创建租户管理员账号：新建租户不自动建 admin（D-08），由平台管理员切换进租户后创建。
-- =====================================================================================

-- 恢复原 sql_mode
SET SESSION sql_mode = @OLD_SQL_MODE;

-- =====================================================================================
-- 9. 执行后自检（可直接运行，全部应返回期望值）
-- =====================================================================================
-- 8.1 平台租户存在且 tenant_id = 0
--     SELECT tenant_id, tenant_code, tenant_name, status, del_flag FROM sys_tenant WHERE tenant_id = 0;
--     期望：1 行，tenant_id=0，tenant_code='platform'，status='0'，del_flag='0'
--
-- 8.2 超级管理员存在
--     SELECT user_id, tenant_id, username, nickname, status, del_flag FROM sys_user WHERE user_id = 1;
--     期望：1 行，tenant_id=0，username='admin'，status='0'，del_flag='0'
--
-- 8.3 默认角色 4 行
--     SELECT role_id, role_key, data_scope, status FROM sys_role WHERE tenant_id = 0 AND del_flag='0' ORDER BY role_id;
--     期望：1 super_admin/1/0、2 tenant_admin/1/0、3 tenant_user/5/0、4 auditor/5/0
--
-- 9.4 平台模板菜单（含 OSS 后约 61 行，以 COUNT(*) 为准）
--     SELECT COUNT(*) AS total,
--            SUM(menu_type IN ('M','C')) AS mc_count,
--            SUM(menu_type = 'F')        AS f_count
--     FROM sys_menu WHERE tenant_id = 0 AND del_flag='0';
--     期望：total>=61（随功能扩展递增）
--
-- 8.5 权限码 45 个（去重后）
--     SELECT COUNT(DISTINCT perms) FROM sys_menu
--     WHERE tenant_id = 0 AND del_flag='0' AND perms IS NOT NULL AND perms <> '';
--     期望：45
--
-- 8.6 权限码与 permission-model.md §3.3 逐条一致（差集应为 0 行）
--     SELECT perms FROM sys_menu WHERE tenant_id=0 AND del_flag='0' AND perms IS NOT NULL
--     AND perms NOT IN (
--       'system:tenant:list','system:tenant:query','system:tenant:add','system:tenant:edit',
--       'system:tenant:status','system:tenant:remove','system:tenant:config','system:tenant:switch',
--       'system:user:list','system:user:query','system:user:add','system:user:edit',
--       'system:user:status','system:user:resetPwd','system:user:assignRole','system:user:remove',
--       'system:role:list','system:role:add','system:role:edit','system:role:status',
--       'system:role:remove','system:role:assignMenu','system:role:dataScope',
--       'system:menu:list','system:menu:add','system:menu:edit','system:menu:remove',
--       'system:dept:list','system:dept:add','system:dept:edit','system:dept:remove',
--       'system:profile:query','system:profile:edit',
--       'system:dict:list','system:dict:add','system:dict:edit','system:dict:remove',
--       'monitor:session:list','monitor:session:forceLogout',
--       'monitor:loginlog:list','monitor:operlog:list',
--       'demo:product:list','demo:product:add','demo:product:edit','demo:product:remove'
--     );
--     期望：0 行（脚本多出的码）——反向差集同样应 0 行（脚本缺的码）
--
-- 8.7 模板角色授权 98 行（48 + 40 + 4 + 6）
--     SELECT role_id, COUNT(*) FROM sys_role_menu
--     WHERE tenant_id = 0 AND del_flag='0' GROUP BY role_id ORDER BY role_id;
--     期望：1→48、2→40、3→4、4→6，合计 98
--
-- 8.8 admin 绑定 super_admin
--     SELECT COUNT(*) FROM sys_user_role WHERE tenant_id=0 AND user_id=1 AND role_id=1 AND del_flag='0';
--     期望：1
--
-- 8.9 幂等验证：整段脚本重复执行后，以上 8.1~8.8 的结果必须完全一致。
-- =====================================================================================
-- 变更记录
--   v1.0 2026-12-09 G2 首次产出：模板授权 94 行（48+36+4+6）
--   v1.1 2026-12-09 tenant_admin 增加 1600~1603 字典菜单
--   v1.2 2026-12-16 db 目录：文件管理菜单 1650~1666 + OSS 服务商字典
-- =====================================================================================
-- END OF FILE
-- =====================================================================================

-- --- 4) mtrbac_demo 模块库（MT_PROFILE=full）-----------------------------------------
USE `mtrbac_demo`;
SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

DROP TABLE IF EXISTS `demo_product`;
CREATE TABLE `demo_product` (
  `product_id`   BIGINT        NOT NULL AUTO_INCREMENT           COMMENT '商品ID（主键）',
  `tenant_id`    BIGINT        NOT NULL                          COMMENT '所属租户ID',
  `product_code` VARCHAR(30)   NOT NULL                          COMMENT '商品编码，租户内唯一',
  `product_name` VARCHAR(100)  NOT NULL                          COMMENT '商品名称',
  `dept_id`      BIGINT        NULL     DEFAULT NULL             COMMENT '归属部门ID（数据权限部门维度）',
  `price`        DECIMAL(12,2) NOT NULL DEFAULT 0.00             COMMENT '单价',
  `stock`        INT           NOT NULL DEFAULT 0                COMMENT '库存',
  `status`       CHAR(1)       NOT NULL DEFAULT '0'              COMMENT '0=上架、1=下架',
  `remark`       VARCHAR(500)  NULL     DEFAULT NULL             COMMENT '备注',
  `create_by`    BIGINT        NOT NULL DEFAULT 0                COMMENT '创建人（数据权限仅本人维度）',
  `create_time`  DATETIME      NOT NULL                          COMMENT '创建时间',
  `update_by`    BIGINT        NULL     DEFAULT NULL             COMMENT '修改人',
  `update_time`  DATETIME      NULL     DEFAULT NULL             COMMENT '修改时间',
  `del_flag`     CHAR(1)       NOT NULL DEFAULT '0'              COMMENT '0=正常、2=删除',
  PRIMARY KEY (`product_id`),
  UNIQUE KEY `uk_tenant_product_code` (`tenant_id`, `product_code`, `del_flag`),
  KEY `idx_tenant_dept` (`tenant_id`, `dept_id`),
  KEY `idx_tenant_create_by` (`tenant_id`, `create_by`),
  KEY `idx_tenant_status` (`tenant_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC
  COMMENT='示例商品表（模块库）';

SET FOREIGN_KEY_CHECKS = 1;