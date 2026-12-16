package com.mt.system.dto;

import com.mt.framework.core.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 用户分页查询条件。
 *
 * @author shang
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class UserQuery extends PageQuery {

    private static final long serialVersionUID = 1L;

    /** 模糊 */
    private String username;

    /** 模糊 */
    private String nickname;

    private Long deptId;

    /** deptId 是否含下级（默认 false） */
    private Boolean includeChild;

    /** 0=正常、1=停用 */
    private String status;

    /** 模糊 */
    private String phone;
}
