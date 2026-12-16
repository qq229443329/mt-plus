-- =====================================================================================
--  多租户 RBAC 通用框架（mtrbac）— 建表脚本（G2 设计产出）
-- =====================================================================================
--  文档编号 : mtrbac-db-schema-v1.0
--  阶段     : G2 设计
--  版本     : v1.0
--  日期     : 2026-12-09
--  主责     : dev
--  上游依据 : docs/01-product/data-dictionary.md（字段级唯一权威）
--             docs/02-design/tech-spec.md（§12.1 C-01、§12.2 C-02 落地写法）
--  目标库   : MySQL 8.0+，InnoDB，utf8mb4 / utf8mb4_0900_ai_ci
--  可重复执行: 是（DROP TABLE IF EXISTS + CREATE TABLE）
--  表数量   : 12 张 sys_ 表 + 1 张 demo_product = 13 张
--             （v1.1 起按 Lead 裁决 D-14 新增 sys_dict_type / sys_dict_data）
-- =====================================================================================
--  【执行顺序】本脚本必须在 seed-data.sql 之前执行。
--  【执行方式】mysql -h127.0.0.1 -P3306 -u<user> -p <dbname> < db-schema.sql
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
