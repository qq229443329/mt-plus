-- 存储配置：测试连接 / 创建桶 按钮权限（菜单 1665~1666）
INSERT INTO sys_menu SELECT 1665, 0, 1660, '配置测试', 'F', NULL, NULL, 'system:oss:config:test', NULL, 5, '0', '0', NULL, 0, NOW(), NULL, NULL, '0' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE tenant_id = 0 AND menu_id = 1665 AND del_flag = '0');
INSERT INTO sys_menu SELECT 1666, 0, 1660, '创建桶', 'F', NULL, NULL, 'system:oss:config:createBucket', NULL, 6, '0', '0', NULL, 0, NOW(), NULL, NULL, '0' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE tenant_id = 0 AND menu_id = 1666 AND del_flag = '0');

INSERT INTO sys_role_menu (tenant_id, role_id, menu_id, create_by, create_time, del_flag)
SELECT 0, 1, m.menu_id, 0, NOW(), '0' FROM sys_menu m
WHERE m.tenant_id = 0 AND m.menu_id IN (1665, 1666) AND m.del_flag = '0'
  AND NOT EXISTS (SELECT 1 FROM sys_role_menu rm WHERE rm.tenant_id = 0 AND rm.role_id = 1 AND rm.menu_id = m.menu_id AND rm.del_flag = '0');

INSERT INTO sys_role_menu (tenant_id, role_id, menu_id, create_by, create_time, del_flag)
SELECT 0, 2, m.menu_id, 0, NOW(), '0' FROM sys_menu m
WHERE m.tenant_id = 0 AND m.menu_id IN (1665, 1666) AND m.del_flag = '0'
  AND NOT EXISTS (SELECT 1 FROM sys_role_menu rm WHERE rm.tenant_id = 0 AND rm.role_id = 2 AND rm.menu_id = m.menu_id AND rm.del_flag = '0');