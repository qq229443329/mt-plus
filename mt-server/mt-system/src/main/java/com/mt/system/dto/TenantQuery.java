package com.mt.system.dto;

import com.mt.framework.core.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 租户分页查询条件。
 *
 * @author shang
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class TenantQuery extends PageQuery {

    private static final long serialVersionUID = 1L;

    /** 模糊 */
    private String tenantCode;

    /** 模糊 */
    private String tenantName;

    /** 精确：0=启用、1=停用 */
    private String status;
}
