-- =============================================================================
-- sql-asserts.sql — G4 数据层断言（只读 SELECT，供人工执行留档）
-- 用途：PowerShell 脚本无法直连数据库（本机无 mysql CLI），用例中「DB 断言」在此执行
-- 安全红线：只允许在 mtrbac 库执行；本文件**全部为 SELECT**，禁止任何 DML/DDL
-- 执行方式（任选）：
--   1) mysql -h 127.0.0.1 -P 3306 -u root -p --default-character-set=utf8mb4 mtrbac < sql-asserts.sql
--   2) 任意 GUI 客户端（Navicat/DBeaver/IDEA Database）连 mtrbac 后逐段执行
--   3) JDBC/应用侧只读接口（脚本内已做接口侧间接断言）
-- 每段给出「期望值」，与 docs/04-qa/test-cases.md 的用例编号对应
-- =============================================================================

-- -----------------------------------------------------------------------------
-- A-1 环境自检（E-4 / E-5 / E-6）：初始化数据与中文
-- 期望：platform_tenant=1；admin_rows≥1；role_rows≥4；下段「平台模板」专查 tenant_id=0：菜单 63、模板授权 128；全库 DISTINCT perms≥60
-- 对应：TC-195、TC-REG-02、TC-REG-03、TC-DICT-01
-- -----------------------------------------------------------------------------
SELECT
  (SELECT COUNT(*) FROM sys_tenant WHERE tenant_id = 0)                              AS platform_tenant,
  (SELECT COUNT(*) FROM sys_user   WHERE username = 'admin')                          AS admin_rows,
  (SELECT COUNT(*) FROM sys_role   WHERE del_flag = 0)                                AS role_rows,
  (SELECT COUNT(*) FROM sys_menu WHERE tenant_id = 0 AND del_flag = 0)              AS platform_menu_rows,
  (SELECT COUNT(*) FROM sys_role_menu WHERE tenant_id = 0 AND del_flag = 0)         AS platform_role_menu_rows,
  (SELECT COUNT(*) FROM sys_user_role WHERE del_flag = 0)                             AS user_role_rows,
  (SELECT COUNT(DISTINCT perms) FROM sys_menu WHERE perms <> '' AND perms IS NOT NULL) AS perm_codes;

-- 中文未乱码（P-02）：期望 menu_name = '个人中心'
SELECT menu_id, menu_name, menu_type, visible
FROM sys_menu
WHERE menu_id = 1800;

-- 菜单树结构（AC-F36-1）：期望 63 行、根节点 4 个（1000/1700/1800/1900）
SELECT COUNT(*) AS total_nodes,
       SUM(CASE WHEN parent_id = 0 THEN 1 ELSE 0 END) AS root_nodes,
       SUM(CASE WHEN menu_type = 'F' THEN 1 ELSE 0 END) AS button_nodes,
       SUM(CASE WHEN menu_type IN ('M','C') THEN 1 ELSE 0 END) AS menu_nodes
FROM sys_menu
WHERE tenant_id = 0 AND del_flag = 0;

-- 模板角色授权行数：期望 super_admin=63、tenant_admin=55、tenant_user=4、auditor=6（合计 128）
SELECT r.role_key, COUNT(rm.menu_id) AS granted_menus
FROM sys_role r
LEFT JOIN sys_role_menu rm ON rm.role_id = r.role_id AND rm.del_flag = 0
WHERE r.tenant_id = 0 AND r.del_flag = 0
GROUP BY r.role_key
ORDER BY r.role_key;

-- tenant_admin 是否已获字典授权（D-21）：期望 4 行（1600/1601/1602/1603）
SELECT rm.menu_id, m.menu_name, m.perms
FROM sys_role_menu rm
JOIN sys_role r ON r.role_id = rm.role_id
JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE r.role_key = 'tenant_admin' AND r.tenant_id = 0 AND rm.del_flag = 0
  AND m.menu_id BETWEEN 1600 AND 1603;

-- -----------------------------------------------------------------------------
-- B 唯一索引最左前缀（AC-35-1 / TC-DICT-05 / F-62）
-- 期望：除 sys_tenant 外，所有 uk_ 索引第一列为 tenant_id
-- -----------------------------------------------------------------------------
SELECT TABLE_NAME, INDEX_NAME, SEQ_IN_INDEX, COLUMN_NAME
FROM information_schema.STATISTICS
WHERE TABLE_SCHEMA = 'mtrbac' AND INDEX_NAME LIKE 'uk\_%'
ORDER BY TABLE_NAME, INDEX_NAME, SEQ_IN_INDEX;

-- 业务表是否都含 tenant_id（F-62）：期望 missing_tenant_id = 0
SELECT COUNT(*) AS tables_total,
       SUM(CASE WHEN COLUMN_NAME = 'tenant_id' THEN 1 ELSE 0 END) AS with_tenant_id
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = 'mtrbac'
  AND TABLE_NAME IN ('sys_user','sys_role','sys_menu','sys_dept','sys_user_role','sys_role_menu',
                     'sys_role_dept','sys_login_log','sys_oper_log','demo_product',
                     'sys_dict_type','sys_dict_data')
  AND COLUMN_NAME = 'tenant_id';

-- -----------------------------------------------------------------------------
-- C 跨租户隔离（TC-143 / TC-144 / HS-03）：租户 B 数据必须未被租户 A 的越权尝试改动
-- 用法：在越权用例执行前后各跑一次，两次结果必须完全一致
-- 期望：nickname / update_time 与执行前一致；del_flag = '0'
-- -----------------------------------------------------------------------------
SELECT user_id, tenant_id, username, nickname, phone, status, del_flag, update_time
FROM sys_user
WHERE tenant_id = 2
ORDER BY user_id;

-- 商品跨租户（TC-161 / HS-03）：期望租户 B 商品 create_by 属于租户 B，且 del_flag 未变
SELECT product_id, tenant_id, product_code, product_name, dept_id, create_by, del_flag, update_time
FROM demo_product
WHERE tenant_id = 2
ORDER BY product_id;

-- -----------------------------------------------------------------------------
-- D 数据范围（TC-132~TC-142 / TC-REG-12）
-- 期望：a_dev（scope=5）仅能看到自己创建的数据；a_mgr（scope=3）仅本部门
-- -----------------------------------------------------------------------------
-- D-1 用户数据范围基线：各账号的部门与角色
SELECT u.user_id, u.tenant_id, u.username, u.dept_id, d.dept_name, u.status, u.del_flag,
       GROUP_CONCAT(r.role_key ORDER BY r.role_id) AS roles,
       GROUP_CONCAT(r.data_scope ORDER BY r.role_id) AS scopes
FROM sys_user u
LEFT JOIN sys_dept d ON d.dept_id = u.dept_id AND d.tenant_id = u.tenant_id
LEFT JOIN sys_user_role ur ON ur.user_id = u.user_id AND ur.del_flag = 0
LEFT JOIN sys_role r ON r.role_id = ur.role_id AND r.del_flag = 0
WHERE u.tenant_id = 1 AND u.del_flag = 0
GROUP BY u.user_id, u.tenant_id, u.username, u.dept_id, d.dept_name, u.status, u.del_flag
ORDER BY u.user_id;

-- D-2 商品与创建人/部门（scope=5 只按 create_by；scope=3/4 只按 dept_id）
SELECT product_id, tenant_id, product_name, dept_id, create_by, del_flag
FROM demo_product
WHERE tenant_id = 1 AND del_flag = 0
ORDER BY create_by, product_id;

-- D-3 角色数据范围配置（AC-21-2 / AC-21-5）：dataScope=2 才有 sys_role_dept 行
SELECT r.role_id, r.role_key, r.data_scope, COUNT(rd.dept_id) AS role_dept_rows
FROM sys_role r
LEFT JOIN sys_role_dept rd ON rd.role_id = r.role_id AND rd.del_flag = 0
WHERE r.tenant_id = 1 AND r.del_flag = 0
GROUP BY r.role_id, r.role_key, r.data_scope
ORDER BY r.role_id;

-- -----------------------------------------------------------------------------
-- E 逻辑删除与关联一致性（AC-19-1 / AC-22-5 / AC-27-1 / TC-068）
-- 期望：不存在 del_flag=0 的孤儿关联行（关联表指向已删除的主表）
-- -----------------------------------------------------------------------------
-- E-1 用户-角色关联指向已删除角色（期望 0 行）
SELECT ur.user_id, ur.role_id, ur.del_flag
FROM sys_user_role ur
JOIN sys_role r ON r.role_id = ur.role_id
WHERE ur.del_flag = 0 AND r.del_flag = 2;

-- E-2 角色-菜单关联指向已删除菜单（期望 0 行）
SELECT rm.role_id, rm.menu_id, rm.del_flag
FROM sys_role_menu rm
JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE rm.del_flag = 0 AND m.del_flag = 2;

-- E-3 同租户同用户名有效行必须唯一（AC-14-4 / TC-068）：期望每个 (tenant_id, username) 最多 1 行 del_flag=0
SELECT tenant_id, username, COUNT(*) AS active_rows
FROM sys_user
WHERE del_flag = 0
GROUP BY tenant_id, username
HAVING COUNT(*) > 1;

-- E-4 逻辑删除后唯一列已改写（C-02）：期望已删除行的 username 带后缀（≠ 原值）
SELECT user_id, tenant_id, username, del_flag
FROM sys_user
WHERE del_flag = 2
ORDER BY user_id DESC
LIMIT 20;

-- -----------------------------------------------------------------------------
-- F 审计（TC-168 ~ TC-176）
-- -----------------------------------------------------------------------------
-- F-1 登录日志：成功/失败各若干，tenant_id 与 username 正确
SELECT info_id, tenant_id, username, ipaddr, browser, os, status, msg, login_time
FROM sys_login_log
ORDER BY info_id DESC
LIMIT 20;

-- F-2 操作日志：业务类型覆盖 1~6，密码脱敏为 ***，oper_param 长度 ≤ 2000
SELECT oper_id, tenant_id, title, business_type, oper_name, status,
       CHAR_LENGTH(oper_param) AS param_len,
       CASE WHEN oper_param LIKE '%***%' THEN 'masked' ELSE '-' END AS mask_flag,
       LEFT(error_msg, 60) AS err, cost_time, oper_time
FROM sys_oper_log
ORDER BY oper_id DESC
LIMIT 20;

-- F-3 越权失败是否留痕（HS-03）：期望存在 error_mm rusg 含 A0302 的失败记录
SELECT COUNT(*) AS a0302_failed_rows
FROM sys_oper_log
WHERE status = 1 AND error_msg LIKE '%A0302%';

-- -----------------------------------------------------------------------------
-- G 多数据源（TC-159 / TC-160）：模块独立库数据落在 mtrbac_demo
-- 期望：mtrbac 库与 mtrbac_demo 库的 demo_product 行数分别符合预期（full 形态只写后者）
-- -----------------------------------------------------------------------------
SELECT 'mtrbac' AS db_name, COUNT(*) AS product_rows FROM demo_product
UNION ALL
SELECT 'mtrbac_demo' AS db_name, COUNT(*) FROM mtrbac_demo.demo_product;

-- -----------------------------------------------------------------------------
-- H 字典（TC-DICT-02 / TC-DICT-03 / TC-DICT-05）
-- -----------------------------------------------------------------------------
SELECT dt.dict_type_id, dt.tenant_id, dt.dict_type, dt.dict_name, dt.status, dt.del_flag,
       (SELECT COUNT(*) FROM sys_dict_data dd WHERE dd.dict_type = dt.dict_type AND dd.tenant_id = dt.tenant_id AND dd.del_flag = 0) AS data_rows
FROM sys_dict_type dt
WHERE dt.del_flag = 0
ORDER BY dt.tenant_id, dt.dict_type_id;

-- =============================================================================
-- 说明：本文件所有语句均为只读；若某段查询结果与「期望值」不符，
--       按 docs/04-qa/test-cases.md 对应 TC 编号提缺陷，并附上本段查询输出。
-- =============================================================================
