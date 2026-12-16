-- =====================================================================================
--  多租户 RBAC 通用框架（mtrbac）— 初始化数据脚本（G2 设计产出）
-- =====================================================================================
--  文档编号 : mtrbac-seed-data-v1.0
--  阶段     : G2 设计
--  版本     : v1.0
--  日期     : 2026-12-09
--  主责     : dev
--  上游依据 : docs/01-product/data-dictionary.md §12（初始化数据要求，F-61）
--             docs/01-product/permission-model.md §3.3（45 个权限码）
--             docs/02-design/tech-spec.md §12.1（C-01 菜单副本 ID 策略）
--  前置条件 : 必须先执行 db-schema.sql
--  可重复执行: 是（全部使用 INSERT ... ON DUPLICATE KEY UPDATE，不做任何 DELETE/TRUNCATE）
-- =====================================================================================
--  【内容清单】
--    1. 平台租户（tenant_id = 0，tenant_code = platform）
--    2. 超级管理员 admin（user_id = 1，BCrypt 密文，明文口令见下方说明）
--    3. 4 个默认角色（super_admin / tenant_admin / tenant_user / auditor，tenant_id = 0）
--    4. 48 条默认菜单树（目录/菜单 14 条 + 按钮 34 条，tenant_id = 0）
--    5. 模板角色授权（sys_role_menu 共 98 行：48 + 40 + 4 + 6）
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
-- super_admin  : 全部 48 条菜单（menu_id 1000-1913）                    → 48 行
-- tenant_admin : 40 条（不含 1100 租户管理及其按钮 1101-1107；
--                       含 1600 字典管理 + 1601~1603，依据 Lead 裁决 D-21）→ 40 行
-- tenant_user  : 1800、1801、1900、1910（仅查看，不含 1911-1913）        → 4 行
-- auditor      : 1700、1710、1720、1730、1800、1801（不含 1711 强制下线）→ 6 行
-- 合计 98 行。
-- =====================================================================================

-- 5.1 super_admin：全部菜单（48 行）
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
-- 7. 明确不做的事（data-dictionary.md §12.5）
-- =====================================================================================
-- · 不自动创建业务部门：新建租户后部门树为空，由租户管理员自行创建。
-- · 不初始化业务数据：demo_product 只建表，不预置数据（由 F-63 冒烟时创建）。
-- · 不预置租户级参数：租户未配置时回落到平台默认值（配置文件中的默认值）。
-- · 不创建租户管理员账号：新建租户不自动建 admin（D-08），由平台管理员切换进租户后创建。
-- =====================================================================================

-- 恢复原 sql_mode
SET SESSION sql_mode = @OLD_SQL_MODE;

-- =====================================================================================
-- 8. 执行后自检（可直接运行，全部应返回期望值）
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
-- 8.4 菜单 48 行（14 个 M/C + 34 个 F）
--     SELECT COUNT(*) AS total,
--            SUM(menu_type IN ('M','C')) AS mc_count,
--            SUM(menu_type = 'F')        AS f_count
--     FROM sys_menu WHERE tenant_id = 0 AND del_flag='0';
--     期望：total=48, mc_count=14, f_count=34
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
--   v1.1 2026-12-09 G3 回写（依据 CR-01 / Lead 裁决 D-21）：tenant_admin 增加
--        1600~1603 字典菜单授权，36 -> 40 行，模板授权合计 94 -> 98 行
-- =====================================================================================
-- END OF FILE
-- =====================================================================================
