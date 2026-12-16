-- =====================================================================================
-- mt-plus QA 测试数据（禁止生产）— 需先执行 init.sql
-- =====================================================================================

USE `mtrbac`;
-- =====================================================================================
--  mtrbac — 测试数据脚本（QA 执行阶段专用）【执行于 mtrbac 库（系统库）】
-- =====================================================================================
--  文档编号 : mtrbac-seed-test-v1.1（D-35 拆分：demo 数据移至 seed-test-data-demo.sql）
--  阶段     : G3（B4 交付）
--  日期     : 2026-12-09
--  执行库   : **mtrbac**（系统库）。执行前请先 `USE mtrbac;` 或连接串指向该库。
--  前置条件 : 已在该库执行 db-schema.sql + seed-data.sql（平台租户与 admin 已存在）
--  配套脚本 : docs/02-design/seed-test-data-demo.sql（mtrbac_demo 库的 demo_product 数据）
--  适用环境 : 仅测试环境
-- =====================================================================================
--
--  ██  禁 止 用 于 生 产  ██
--  本脚本会 DELETE 租户 1/2 的全部业务数据并重建，密码为公开已知明文，
--  仅供 QA 执行阶段造数使用。生产环境严禁执行。
--
-- =====================================================================================
--  【密码说明】
--   所有测试账号统一明文口令：Test@1234
--   BCrypt 摘要（cost=10，已用 BCryptPasswordEncoder.matches 实测通过）：
--     $2a$10$OxjRMAJdXUfje28VFyObu.yamdWtBA7RQq9STbslP7s6yMyFS4k/K
--   口令由脚本参数/环境变量传入更安全；本脚本为便于自动化执行写死该已知摘要。
--   部署后请立即修改（F-16 自助改密）。
--
--  【菜单副本说明（C-01）】
--   SQL 版用**固定 ID 偏移**生成租户菜单副本（tenantA: +10000，tenantB: +20000），
--   应用运行期的真实开通逻辑用 AUTO_INCREMENT（从 10000 起）。
--   两者都满足 C-01 的约束："副本使用新 ID、perms 原样复制"；
--   区别仅在于 ID 分配方式，不影响任何业务语义与权限判定。
--
--  【可重复执行】
--   是。先 DELETE 租户 1/2 的全部数据（关联表 → 业务表 → 主表），再重建。
--   平台租户（0）与 admin 用 INSERT ... ON DUPLICATE KEY UPDATE 保证存在。
-- =====================================================================================

SET @OLD_SQL_MODE = @@SESSION.sql_mode;
SET SESSION sql_mode = CONCAT(@@SESSION.sql_mode, ',NO_AUTO_VALUE_ON_ZERO');

-- -------------------------------------------------------------------------------------
-- 0. 平台租户 + admin（若 seed-data.sql 已执行则为幂等更新）
-- -------------------------------------------------------------------------------------
INSERT INTO `sys_tenant` (`tenant_id`, `tenant_code`, `tenant_name`, `status`, `remark`,
                          `create_by`, `create_time`, `del_flag`)
VALUES (0, 'platform', '平台租户', '0', '系统内置平台租户，不可停用/删除', 0, NOW(), '0')
ON DUPLICATE KEY UPDATE `tenant_name` = '平台租户', `status` = '0', `del_flag` = '0';

INSERT INTO `sys_user` (`user_id`, `tenant_id`, `dept_id`, `username`, `nickname`, `password`,
                        `gender`, `status`, `create_by`, `create_time`, `del_flag`)
VALUES (1, 0, NULL, 'admin', '超级管理员',
        '$2a$10$7JB720yubVSZvUI0rEqK/.VqGOZTH.ulu33dHOiBE8ByOhJIrdAu2',
        '0', '0', 0, NOW(), '0')
ON DUPLICATE KEY UPDATE `password` = VALUES(`password`), `status` = '0', `del_flag` = '0';

-- -------------------------------------------------------------------------------------
-- 1. 清理租户 1/2 的既有数据（顺序：关联表 → 业务表 → 主表）
-- -------------------------------------------------------------------------------------
DELETE FROM `sys_user_role`  WHERE `tenant_id` IN (1, 2);
DELETE FROM `sys_role_menu`  WHERE `tenant_id` IN (1, 2);
DELETE FROM `sys_role_dept`  WHERE `tenant_id` IN (1, 2);
DELETE FROM `sys_role`       WHERE `tenant_id` IN (1, 2);
DELETE FROM `sys_user`       WHERE `tenant_id` IN (1, 2);
DELETE FROM `sys_dept`       WHERE `tenant_id` IN (1, 2);
DELETE FROM `sys_menu`       WHERE `tenant_id` IN (1, 2);
DELETE FROM `sys_tenant`     WHERE `tenant_id` IN (1, 2);

-- -------------------------------------------------------------------------------------
-- 2. 两个业务租户
-- -------------------------------------------------------------------------------------
INSERT INTO `sys_tenant` (`tenant_id`, `tenant_code`, `tenant_name`, `status`, `remark`,
                          `create_by`, `create_time`, `del_flag`)
VALUES
  (1, 'tenantA', '租户A', '0', 'QA 测试租户 A', 0, NOW(), '0'),
  (2, 'tenantB', '租户B', '0', 'QA 测试租户 B', 0, NOW(), '0');

-- -------------------------------------------------------------------------------------
-- 3. 菜单副本（每租户 48 条，perms 原样复制）
--    tenantA: menu_id +10000；tenantB: menu_id +20000；根节点 parent_id 保持 0
-- -------------------------------------------------------------------------------------
INSERT INTO `sys_menu`
  (`menu_id`, `tenant_id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `perms`,
   `icon`, `order_num`, `visible`, `status`, `remark`, `create_by`, `create_time`, `del_flag`)
SELECT `menu_id` + 10000, 1,
       IF(`parent_id` = 0, 0, `parent_id` + 10000),
       `menu_name`, `menu_type`, `path`, `component`, `perms`, `icon`, `order_num`,
       `visible`, `status`, `remark`, 0, NOW(), '0'
FROM `sys_menu` WHERE `tenant_id` = 0 AND `del_flag` = '0' AND `menu_id` BETWEEN 1000 AND 1913;

INSERT INTO `sys_menu`
  (`menu_id`, `tenant_id`, `parent_id`, `menu_name`, `menu_type`, `path`, `component`, `perms`,
   `icon`, `order_num`, `visible`, `status`, `remark`, `create_by`, `create_time`, `del_flag`)
SELECT `menu_id` + 20000, 2,
       IF(`parent_id` = 0, 0, `parent_id` + 20000),
       `menu_name`, `menu_type`, `path`, `component`, `perms`, `icon`, `order_num`,
       `visible`, `status`, `remark`, 0, NOW(), '0'
FROM `sys_menu` WHERE `tenant_id` = 0 AND `del_flag` = '0' AND `menu_id` BETWEEN 1000 AND 1913;

-- -------------------------------------------------------------------------------------
-- 4. 模板角色副本（tenant_admin / tenant_user / auditor，各租户 3 个）
--    tenantA: 1002/1003/1004；tenantB: 2002/2003/2004
-- -------------------------------------------------------------------------------------
INSERT INTO `sys_role` (`role_id`, `tenant_id`, `role_name`, `role_key`, `role_sort`, `data_scope`,
                        `status`, `remark`, `create_by`, `create_time`, `del_flag`)
SELECT `role_id` + 1000, 1, `role_name`, `role_key`, `role_sort`, `data_scope`,
       `status`, `remark`, 0, NOW(), '0'
FROM `sys_role` WHERE `tenant_id` = 0 AND `role_id` IN (2, 3, 4) AND `del_flag` = '0';

INSERT INTO `sys_role` (`role_id`, `tenant_id`, `role_name`, `role_key`, `role_sort`, `data_scope`,
                        `status`, `remark`, `create_by`, `create_time`, `del_flag`)
SELECT `role_id` + 2000, 2, `role_name`, `role_key`, `role_sort`, `data_scope`,
       `status`, `remark`, 0, NOW(), '0'
FROM `sys_role` WHERE `tenant_id` = 0 AND `role_id` IN (2, 3, 4) AND `del_flag` = '0';

-- -------------------------------------------------------------------------------------
-- 5. 模板角色授权副本（每租户 50 行 = 40 + 4 + 6）
-- -------------------------------------------------------------------------------------
INSERT INTO `sys_role_menu` (`tenant_id`, `role_id`, `menu_id`, `create_by`, `create_time`, `del_flag`)
SELECT 1, `role_id` + 1000, `menu_id` + 10000, 0, NOW(), '0'
FROM `sys_role_menu`
WHERE `tenant_id` = 0 AND `role_id` IN (2, 3, 4) AND `del_flag` = '0';

INSERT INTO `sys_role_menu` (`tenant_id`, `role_id`, `menu_id`, `create_by`, `create_time`, `del_flag`)
SELECT 2, `role_id` + 2000, `menu_id` + 20000, 0, NOW(), '0'
FROM `sys_role_menu`
WHERE `tenant_id` = 0 AND `role_id` IN (2, 3, 4) AND `del_flag` = '0';

-- -------------------------------------------------------------------------------------
-- 6. 部门（每租户 2 个，父子关系，用于验证 ancestors 与 data_scope=4）
--    tenantA: 101 总部（根）→ 102 研发部；tenantB: 201 总部（根）→ 202 研发部
-- -------------------------------------------------------------------------------------
INSERT INTO `sys_dept` (`dept_id`, `tenant_id`, `parent_id`, `ancestors`, `dept_name`, `order_num`,
                        `status`, `create_by`, `create_time`, `del_flag`)
VALUES
  (101, 1, 0,   '0',      '总部',   1, '0', 0, NOW(), '0'),
  (102, 1, 101, '0,101',  '研发部', 2, '0', 0, NOW(), '0'),
  (201, 2, 0,   '0',      '总部',   1, '0', 0, NOW(), '0'),
  (202, 2, 201, '0,201',  '研发部', 2, '0', 0, NOW(), '0');

-- -------------------------------------------------------------------------------------
-- 7. 5 类数据范围各 1 个角色（每租户）
--    tenantA: 1005(全部) 1006(自定义部门) 1007(本部门) 1008(本部门及以下) 1009(仅本人)
--    tenantB: 2005..2009 同上
-- -------------------------------------------------------------------------------------
INSERT INTO `sys_role` (`role_id`, `tenant_id`, `role_name`, `role_key`, `role_sort`, `data_scope`,
                        `status`, `remark`, `create_by`, `create_time`, `del_flag`)
VALUES
  (1005, 1, '范围1-全部',        'scope1', 11, '1', '0', 'QA：全部数据',       0, NOW(), '0'),
  (1006, 1, '范围2-自定义部门',  'scope2', 12, '2', '0', 'QA：自定义部门',     0, NOW(), '0'),
  (1007, 1, '范围3-本部门',      'scope3', 13, '3', '0', 'QA：本部门',         0, NOW(), '0'),
  (1008, 1, '范围4-本部门及以下','scope4', 14, '4', '0', 'QA：本部门及以下',   0, NOW(), '0'),
  (1009, 1, '范围5-仅本人',      'scope5', 15, '5', '0', 'QA：仅本人',         0, NOW(), '0'),
  (1010, 1, '最小权限',          'minimal',16, '5', '0', 'QA：仅个人中心查看', 0, NOW(), '0'),
  (2005, 2, '范围1-全部',        'scope1', 11, '1', '0', 'QA：全部数据',       0, NOW(), '0'),
  (2006, 2, '范围2-自定义部门',  'scope2', 12, '2', '0', 'QA：自定义部门',     0, NOW(), '0'),
  (2007, 2, '范围3-本部门',      'scope3', 13, '3', '0', 'QA：本部门',         0, NOW(), '0'),
  (2008, 2, '范围4-本部门及以下','scope4', 14, '4', '0', 'QA：本部门及以下',   0, NOW(), '0'),
  (2009, 2, '范围5-仅本人',      'scope5', 15, '5', '0', 'QA：仅本人',         0, NOW(), '0');

-- 范围角色的授权：user 列表/详情 + demo 商品全部动作
-- tenantA: 11200(用户管理) 11201(用户查询) 11910~11913(示例商品)
-- tenantB: 21200 21201 21910~21913
INSERT INTO `sys_role_menu` (`tenant_id`, `role_id`, `menu_id`, `create_by`, `create_time`, `del_flag`)
VALUES
  (1, 1005, 11200, 0, NOW(), '0'), (1, 1005, 11201, 0, NOW(), '0'),
  (1, 1005, 11910, 0, NOW(), '0'), (1, 1005, 11911, 0, NOW(), '0'),
  (1, 1005, 11912, 0, NOW(), '0'), (1, 1005, 11913, 0, NOW(), '0'),
  (1, 1006, 11200, 0, NOW(), '0'), (1, 1006, 11201, 0, NOW(), '0'),
  (1, 1006, 11910, 0, NOW(), '0'), (1, 1006, 11911, 0, NOW(), '0'),
  (1, 1006, 11912, 0, NOW(), '0'), (1, 1006, 11913, 0, NOW(), '0'),
  (1, 1007, 11200, 0, NOW(), '0'), (1, 1007, 11201, 0, NOW(), '0'),
  (1, 1007, 11910, 0, NOW(), '0'), (1, 1007, 11911, 0, NOW(), '0'),
  (1, 1007, 11912, 0, NOW(), '0'), (1, 1007, 11913, 0, NOW(), '0'),
  (1, 1008, 11200, 0, NOW(), '0'), (1, 1008, 11201, 0, NOW(), '0'),
  (1, 1008, 11910, 0, NOW(), '0'), (1, 1008, 11911, 0, NOW(), '0'),
  (1, 1008, 11912, 0, NOW(), '0'), (1, 1008, 11913, 0, NOW(), '0'),
  (1, 1009, 11200, 0, NOW(), '0'), (1, 1009, 11201, 0, NOW(), '0'),
  (1, 1009, 11910, 0, NOW(), '0'), (1, 1009, 11911, 0, NOW(), '0'),
  (1, 1009, 11912, 0, NOW(), '0'), (1, 1009, 11913, 0, NOW(), '0'),
  -- a_min：只有个人中心（11800 C 节点，perms=system:profile:query）
  (1, 1010, 11800, 0, NOW(), '0'),
  (2, 2005, 21200, 0, NOW(), '0'), (2, 2005, 21201, 0, NOW(), '0'),
  (2, 2005, 21910, 0, NOW(), '0'), (2, 2005, 21911, 0, NOW(), '0'),
  (2, 2005, 21912, 0, NOW(), '0'), (2, 2005, 21913, 0, NOW(), '0'),
  (2, 2006, 21200, 0, NOW(), '0'), (2, 2006, 21201, 0, NOW(), '0'),
  (2, 2006, 21910, 0, NOW(), '0'), (2, 2006, 21911, 0, NOW(), '0'),
  (2, 2006, 21912, 0, NOW(), '0'), (2, 2006, 21913, 0, NOW(), '0'),
  (2, 2007, 21200, 0, NOW(), '0'), (2, 2007, 21201, 0, NOW(), '0'),
  (2, 2007, 21910, 0, NOW(), '0'), (2, 2007, 21911, 0, NOW(), '0'),
  (2, 2007, 21912, 0, NOW(), '0'), (2, 2007, 21913, 0, NOW(), '0'),
  (2, 2008, 21200, 0, NOW(), '0'), (2, 2008, 21201, 0, NOW(), '0'),
  (2, 2008, 21910, 0, NOW(), '0'), (2, 2008, 21911, 0, NOW(), '0'),
  (2, 2008, 21912, 0, NOW(), '0'), (2, 2008, 21913, 0, NOW(), '0'),
  (2, 2009, 21200, 0, NOW(), '0'), (2, 2009, 21201, 0, NOW(), '0'),
  (2, 2009, 21910, 0, NOW(), '0'), (2, 2009, 21911, 0, NOW(), '0'),
  (2, 2009, 21912, 0, NOW(), '0'), (2, 2009, 21913, 0, NOW(), '0');

-- data_scope=2 的自定义部门：tenantA → 101（总部）；tenantB → 201（总部）
INSERT INTO `sys_role_dept` (`tenant_id`, `role_id`, `dept_id`, `create_by`, `create_time`, `del_flag`)
VALUES (1, 1006, 101, 0, NOW(), '0'), (2, 2006, 201, 0, NOW(), '0');

-- -------------------------------------------------------------------------------------
-- 8. 测试账号（统一明文口令 Test@1234）
-- -------------------------------------------------------------------------------------
--  1101 a_admin   租户A管理员   dept 101  role 1002(tenant_admin, scope=1)
--  1111 a_scope1  全部数据      dept 102  role 1005(scope=1)
--  1112 a_scope2  自定义部门    dept 102  role 1006(scope=2, dept 101)
--  1113 a_scope3  本部门        dept 102  role 1007(scope=3)
--  1114 a_scope4  本部门及以下  dept 102  role 1008(scope=4)
--  1115 a_scope5  仅本人        dept 102  role 1009(scope=5)
--  1121 a_min     仅个人中心    dept 102  role 1010(minimal)
--  2101 b_admin   租户B管理员   dept 201  role 2002(tenant_admin, scope=1)
--  2111 b_scope5  仅本人        dept 202  role 2009(scope=5)
INSERT INTO `sys_user` (`user_id`, `tenant_id`, `dept_id`, `username`, `nickname`, `password`,
                        `gender`, `status`, `create_by`, `create_time`, `del_flag`)
VALUES
  (1101, 1, 101, 'a_admin',  '租户A管理员', '$2a$10$OxjRMAJdXUfje28VFyObu.yamdWtBA7RQq9STbslP7s6yMyFS4k/K', '0', '0', 0, NOW(), '0'),
  (1111, 1, 102, 'a_scope1', '范围1-全部',   '$2a$10$OxjRMAJdXUfje28VFyObu.yamdWtBA7RQq9STbslP7s6yMyFS4k/K', '1', '0', 0, NOW(), '0'),
  (1112, 1, 102, 'a_scope2', '范围2-自定义', '$2a$10$OxjRMAJdXUfje28VFyObu.yamdWtBA7RQq9STbslP7s6yMyFS4k/K', '1', '0', 0, NOW(), '0'),
  (1113, 1, 102, 'a_scope3', '范围3-本部门', '$2a$10$OxjRMAJdXUfje28VFyObu.yamdWtBA7RQq9STbslP7s6yMyFS4k/K', '1', '0', 0, NOW(), '0'),
  (1114, 1, 102, 'a_scope4', '范围4-及以下', '$2a$10$OxjRMAJdXUfje28VFyObu.yamdWtBA7RQq9STbslP7s6yMyFS4k/K', '1', '0', 0, NOW(), '0'),
  (1115, 1, 102, 'a_scope5', '范围5-仅本人', '$2a$10$OxjRMAJdXUfje28VFyObu.yamdWtBA7RQq9STbslP7s6yMyFS4k/K', '2', '0', 0, NOW(), '0'),
  (1121, 1, 102, 'a_min',    '最小权限',     '$2a$10$OxjRMAJdXUfje28VFyObu.yamdWtBA7RQq9STbslP7s6yMyFS4k/K', '0', '0', 0, NOW(), '0'),
  (2101, 2, 201, 'b_admin',  '租户B管理员', '$2a$10$OxjRMAJdXUfje28VFyObu.yamdWtBA7RQq9STbslP7s6yMyFS4k/K', '0', '0', 0, NOW(), '0'),
  (2111, 2, 202, 'b_scope5', '范围5-仅本人', '$2a$10$OxjRMAJdXUfje28VFyObu.yamdWtBA7RQq9STbslP7s6yMyFS4k/K', '1', '0', 0, NOW(), '0');

INSERT INTO `sys_user_role` (`tenant_id`, `user_id`, `role_id`, `create_by`, `create_time`, `del_flag`)
VALUES
  (1, 1101, 1002, 0, NOW(), '0'),
  (1, 1111, 1005, 0, NOW(), '0'),
  (1, 1112, 1006, 0, NOW(), '0'),
  (1, 1113, 1007, 0, NOW(), '0'),
  (1, 1114, 1008, 0, NOW(), '0'),
  (1, 1115, 1009, 0, NOW(), '0'),
  (1, 1121, 1010, 0, NOW(), '0'),
  (2, 2101, 2002, 0, NOW(), '0'),
  (2, 2111, 2009, 0, NOW(), '0');

-- -------------------------------------------------------------------------------------
-- 9. demo 数据（已拆分，见配套脚本）
-- -------------------------------------------------------------------------------------
--  ██  本脚本只负责 mtrbac 库（系统库）；demo_product 的测试数据在独立库 mtrbac_demo，
--      请另行执行：docs/02-design/seed-test-data-demo.sql（D-35 批准拆分）
--  这样拆分的原因：`mysql` profile 下 @DS("demo") 指向 mtrbac_demo 库，
--  若把 demo 数据写进 mtrbac，会掩盖"模块库路由是否正确"的验证（P-27 的教训）。
-- -------------------------------------------------------------------------------------

SET SESSION sql_mode = @OLD_SQL_MODE;

-- =====================================================================================
-- 10. 执行后自检（期望值）
-- =====================================================================================
--  SELECT tenant_id, COUNT(*) FROM sys_menu WHERE tenant_id IN (0,1,2) GROUP BY tenant_id;
--    期望：0→48、1→48、2→48
--  SELECT tenant_id, COUNT(*) FROM sys_role WHERE tenant_id IN (1,2) GROUP BY tenant_id;
--    期望：1→8（3 模板 + 5 范围 + 1 minimal）、2→6（3 模板 + 3 范围）
--  SELECT tenant_id, COUNT(*) FROM sys_role_menu WHERE tenant_id IN (1,2) GROUP BY tenant_id;
--    期望：1→50+31=81、2→50+18=68（具体以实际授权行为准）
--  SELECT username, tenant_id, dept_id FROM sys_user WHERE tenant_id IN (1,2) ORDER BY user_id;
--    期望：1101/1111/1112/1113/1114/1115/1121（tenant 1）、2101/2111（tenant 2）
--  SELECT dept_id, parent_id, ancestors FROM sys_dept WHERE tenant_id IN (1,2) ORDER BY dept_id;
--    期望：101→0/'0'、102→101/'0,101'、201→0/'0'、202→201/'0,201'
-- =====================================================================================
-- END OF FILE
-- =====================================================================================

USE `mtrbac_demo`;
-- =====================================================================================
--  mtrbac_demo — 测试数据脚本（QA 执行阶段专用）【执行于 mtrbac_demo 库（示例模块独立库）】
-- =====================================================================================
--  文档编号 : mtrbac-seed-test-demo-v1.0
--  阶段     : G3（B4 交付，D-35 批准从 seed-test-data.sql 拆出）
--  日期     : 2026-12-09
--  执行库   : **mtrbac_demo**（示例模块独立库）。执行前请先 `USE mtrbac_demo;`
--             或连接串指向该库；**不要**在 mtrbac 库执行本脚本。
--  前置条件 : ① 已执行 seed-test-data.sql（租户 1/2、部门 101/102/201/202、
--             用户 1101/1111~1115/1121/2101/2111 必须已存在）；
--             ② mtrbac_demo 库已存在 demo_product 表（见 db-schema.sql 第 11 节）。
--  适用环境 : 仅测试环境
-- =====================================================================================
--
--  ██  禁 止 用 于 生 产  ██
--  本脚本会 DELETE mtrbac_demo.demo_product 的测试租户（1/2）数据并重建，
--  仅供 QA 执行阶段造数使用。生产环境严禁执行。
--
-- =====================================================================================
--  【为什么单独一个库、单独一个脚本（D-35 / P-27）】
--   `mysql` profile 下 @DS("demo") 指向 mtrbac_demo 库。若把 demo 数据写进 mtrbac，
--   则"模块库路由是否正确"根本无法验证 —— 数据在错误的库也能被读到（P-27 的教训）。
--   因此 demo 数据必须落在 mtrbac_demo，并且由独立脚本负责。
--
--  【数据权限覆盖（D-QA-05）】
--   dept_id 管 data_scope 2/3/4（部门维度）；create_by 管 data_scope=5（仅本人维度）；
--   两者不互推。下列 6 行刻意覆盖四种组合：
--     A-P1 dept=101 create_by=1101 → 总部数据（a_scope1/2/4 可见，a_scope5 不可见）
--     A-P2 dept=102 create_by=1111 → 研发部、他人创建（a_scope5 不可见）
--     A-P3 dept=102 create_by=1115 → 研发部、a_scope5 自己创建（a_scope5 可见）
--     A-P4 dept=102 create_by=1113 → 研发部、他人创建（a_scope5 不可见）
--     B-P1 dept=201 create_by=2101 → 租户 B（租户 A 的任何账号都不可见 → A0302）
--     B-P2 dept=202 create_by=2111 → 租户 B
--
--  【可重复执行】
--   是。先 DELETE 租户 1/2 的商品数据，再重建（幂等）。
-- =====================================================================================


-- 清理该表全部数据（OBS-002）：本库为测试专用库，整表清空才能保证重复执行后恒为 6 行；
-- 此前只删 tenant_id IN (1,2) 会遗留 tenant_id=0 的早期验证数据，导致实测 8 行。
DELETE FROM `demo_product`;

INSERT INTO `demo_product` (`tenant_id`, `product_code`, `product_name`, `dept_id`, `price`, `stock`,
                            `status`, `create_by`, `create_time`, `del_flag`)
VALUES
  (1, 'A-P1', 'A-总部商品',   101, 10.00, 100, '0', 1101, NOW(), '0'),
  (1, 'A-P2', 'A-研发部商品', 102, 20.00, 100, '0', 1111, NOW(), '0'),
  (1, 'A-P3', 'A-范围5创建',  102, 30.00, 100, '0', 1115, NOW(), '0'),
  (1, 'A-P4', 'A-他人创建',   102, 40.00, 100, '0', 1113, NOW(), '0'),
  (2, 'B-P1', 'B-总部商品',   201, 50.00, 100, '0', 2101, NOW(), '0'),
  (2, 'B-P2', 'B-研发部商品', 202, 60.00, 100, '0', 2111, NOW(), '0');

-- =====================================================================================
-- 执行后自检（期望值）
-- =====================================================================================
--  SELECT tenant_id, COUNT(*) FROM demo_product GROUP BY tenant_id ORDER BY tenant_id;
--    期望：1→4、2→2
--  SELECT product_code, dept_id, create_by FROM demo_product ORDER BY tenant_id, product_code;
--    期望：A-P1/101/1101、A-P2/102/1111、A-P3/102/1115、A-P4/102/1113、B-P1/201/2101、B-P2/202/2111
-- =====================================================================================
-- END OF FILE
-- =====================================================================================