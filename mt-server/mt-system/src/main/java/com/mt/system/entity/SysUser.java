package com.mt.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.mt.framework.mybatis.TenantBaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 用户表实体（登录主体，属于唯一租户）。
 *
 * @author shang
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_user")
public class SysUser extends TenantBaseEntity {

    private static final long serialVersionUID = 1L;

    @TableId(value = "user_id", type = IdType.AUTO)
    private Long userId;

    private Long deptId;

    private String username;

    private String nickname;

    /** BCrypt 摘要；接口出参永不返回 */
    private String password;

    private String email;

    private String phone;

    /** 0=未知、1=男、2=女 */
    private String gender;

    private String avatar;

    /** 0=正常、1=停用 */
    private String status;

    private String loginIp;

    private LocalDateTime loginTime;

    private String remark;
}
