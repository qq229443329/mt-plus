-- OSS 服务商字典（租户级）：配置表单下拉 oss_service_provider
INSERT INTO sys_dict_type (tenant_id, dict_type, dict_name, status, remark, create_by, create_time, del_flag)
SELECT t.tenant_id, 'oss_service_provider', 'OSS服务商', '0', '文件存储配置', 0, NOW(), '0'
FROM sys_tenant t
WHERE t.del_flag = '0'
  AND NOT EXISTS (
    SELECT 1 FROM sys_dict_type dt
    WHERE dt.tenant_id = t.tenant_id AND dt.dict_type = 'oss_service_provider' AND dt.del_flag = '0'
  );

INSERT INTO sys_dict_data (tenant_id, dict_type, dict_label, dict_value, sort, status, create_by, create_time, del_flag)
SELECT t.tenant_id, 'oss_service_provider', '阿里云', 'aliyun', 1, '0', 0, NOW(), '0'
FROM sys_tenant t WHERE t.del_flag = '0'
  AND NOT EXISTS (SELECT 1 FROM sys_dict_data d WHERE d.tenant_id = t.tenant_id AND d.dict_type = 'oss_service_provider' AND d.dict_value = 'aliyun' AND d.del_flag = '0');

INSERT INTO sys_dict_data (tenant_id, dict_type, dict_label, dict_value, sort, status, create_by, create_time, del_flag)
SELECT t.tenant_id, 'oss_service_provider', '腾讯云', 'tencent', 2, '0', 0, NOW(), '0'
FROM sys_tenant t WHERE t.del_flag = '0'
  AND NOT EXISTS (SELECT 1 FROM sys_dict_data d WHERE d.tenant_id = t.tenant_id AND d.dict_type = 'oss_service_provider' AND d.dict_value = 'tencent' AND d.del_flag = '0');

INSERT INTO sys_dict_data (tenant_id, dict_type, dict_label, dict_value, sort, status, create_by, create_time, del_flag)
SELECT t.tenant_id, 'oss_service_provider', '华为云', 'huawei', 3, '0', 0, NOW(), '0'
FROM sys_tenant t WHERE t.del_flag = '0'
  AND NOT EXISTS (SELECT 1 FROM sys_dict_data d WHERE d.tenant_id = t.tenant_id AND d.dict_type = 'oss_service_provider' AND d.dict_value = 'huawei' AND d.del_flag = '0');

INSERT INTO sys_dict_data (tenant_id, dict_type, dict_label, dict_value, sort, status, create_by, create_time, del_flag)
SELECT t.tenant_id, 'oss_service_provider', '七牛云', 'qiniu', 4, '0', 0, NOW(), '0'
FROM sys_tenant t WHERE t.del_flag = '0'
  AND NOT EXISTS (SELECT 1 FROM sys_dict_data d WHERE d.tenant_id = t.tenant_id AND d.dict_type = 'oss_service_provider' AND d.dict_value = 'qiniu' AND d.del_flag = '0');

INSERT INTO sys_dict_data (tenant_id, dict_type, dict_label, dict_value, sort, status, create_by, create_time, del_flag)
SELECT t.tenant_id, 'oss_service_provider', 'minIO', 'minio', 5, '0', 0, NOW(), '0'
FROM sys_tenant t WHERE t.del_flag = '0'
  AND NOT EXISTS (SELECT 1 FROM sys_dict_data d WHERE d.tenant_id = t.tenant_id AND d.dict_type = 'oss_service_provider' AND d.dict_value = 'minio' AND d.del_flag = '0');

INSERT INTO sys_dict_data (tenant_id, dict_type, dict_label, dict_value, sort, status, create_by, create_time, del_flag)
SELECT t.tenant_id, 'oss_service_provider', '其他', 'other', 6, '0', 0, NOW(), '0'
FROM sys_tenant t WHERE t.del_flag = '0'
  AND NOT EXISTS (SELECT 1 FROM sys_dict_data d WHERE d.tenant_id = t.tenant_id AND d.dict_type = 'oss_service_provider' AND d.dict_value = 'other' AND d.del_flag = '0');