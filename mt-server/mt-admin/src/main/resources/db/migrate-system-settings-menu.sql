-- =====================================================================================
-- 增量：系统设置菜单（1640/1641）— 已有 MySQL 库升级用
-- 执行库：mtrbac（仅平台模板 tenant_id=0）
-- 执行后：平台 super_admin 自动拥有新菜单；租户副本需在「租户管理」中已有租户执行
--         TenantProvisioner 逻辑或手工为各 tenant_id 复制菜单（新建租户会自动带副本）
-- =====================================================================================

INSERT INTO sys_menu
  (menu_id, tenant_id, parent_id, menu_name, menu_type, path, component, perms,
   icon, order_num, visible, status, remark, create_by, create_time, update_by, update_time, del_flag)
SELECT 1640, 0, 1000, '系统设置', 'C', 'settings', 'system/settings/index', 'system:settings:list',
       'Tools', 7, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'
FROM DUAL
WHERE NOT EXISTS (
  SELECT 1 FROM sys_menu WHERE tenant_id = 0 AND menu_id = 1640 AND del_flag = '0'
);

INSERT INTO sys_menu
  (menu_id, tenant_id, parent_id, menu_name, menu_type, path, component, perms,
   icon, order_num, visible, status, remark, create_by, create_time, update_by, update_time, del_flag)
SELECT 1641, 0, 1640, '系统设置保存', 'F', NULL, NULL, 'system:settings:edit',
       NULL, 1, '0', '0', NULL, 0, NOW(), NULL, NULL, '0'
FROM DUAL
WHERE NOT EXISTS (
  SELECT 1 FROM sys_menu WHERE tenant_id = 0 AND menu_id = 1641 AND del_flag = '0'
);

-- super_admin（role_id=1）拥有全部模板菜单
INSERT INTO sys_role_menu (tenant_id, role_id, menu_id, create_by, create_time, del_flag)
SELECT 0, 1, m.menu_id, 0, NOW(), '0'
FROM sys_menu m
WHERE m.tenant_id = 0 AND m.menu_id IN (1640, 1641) AND m.del_flag = '0'
  AND NOT EXISTS (
    SELECT 1 FROM sys_role_menu rm
    WHERE rm.tenant_id = 0 AND rm.role_id = 1 AND rm.menu_id = m.menu_id AND rm.del_flag = '0'
  );

-- 租户管理员模板（role_id=2）
INSERT INTO sys_role_menu (tenant_id, role_id, menu_id, create_by, create_time, del_flag)
SELECT 0, 2, m.menu_id, 0, NOW(), '0'
FROM sys_menu m
WHERE m.tenant_id = 0 AND m.menu_id IN (1640, 1641) AND m.del_flag = '0'
  AND NOT EXISTS (
    SELECT 1 FROM sys_role_menu rm
    WHERE rm.tenant_id = 0 AND rm.role_id = 2 AND rm.menu_id = m.menu_id AND rm.del_flag = '0'
  );