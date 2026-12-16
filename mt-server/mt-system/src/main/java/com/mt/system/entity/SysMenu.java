package com.mt.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.mt.framework.mybatis.TenantBaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 菜单/按钮表实体（M=目录、C=菜单、F=按钮）。
 *
 * @author shang
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_menu")
public class SysMenu extends TenantBaseEntity {

    private static final long serialVersionUID = 1L;

    @TableId(value = "menu_id", type = IdType.AUTO)
    private Long menuId;

    private Long parentId;

    private String menuName;

    /** M=目录、C=菜单、F=按钮 */
    private String menuType;

    private String path;

    private String component;

    /** 权限码，格式 模块:对象:动作 */
    private String perms;

    private String icon;

    private Integer orderNum;

    /** 0=显示、1=隐藏（隐藏仍参与路由注册） */
    private String visible;

    /** 0=正常、1=停用 */
    private String status;

    private String remark;
}
