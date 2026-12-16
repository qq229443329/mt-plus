package com.mt.system.dto;

import com.mt.framework.core.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 角色分页查询条件
 *
 * @author shang
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class RoleQuery extends PageQuery {

    private static final long serialVersionUID = 1L;

    private String roleName;

    private String roleKey;

    private String status;
}
