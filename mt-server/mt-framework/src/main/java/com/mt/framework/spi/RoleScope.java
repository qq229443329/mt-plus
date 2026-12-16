package com.mt.framework.spi;

import java.util.List;

/**
 * 用户某个<b>启用角色</b>的数据范围快照。
 *
 * @param roleId 角色 ID
 * @param roleName 角色名称（展示用）
 * @param roleKey 角色标识
 * @param dataScope 1=全部、2=自定义部门、3=本部门、4=本部门及以下、5=仅本人
 * @param deptIds 仅 dataScope=2 时有值
 *
 * @author shang
 */
public record RoleScope(
        long roleId,
        String roleName,
        String roleKey,
        String dataScope,
        List<Long> deptIds
) {
}
