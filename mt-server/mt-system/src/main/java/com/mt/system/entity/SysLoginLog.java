package com.mt.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 登录日志（流水表：只增不改，无 update_* / del_flag）。
 *
 * @author shang
 */
@Data
@TableName("sys_login_log")
public class SysLoginLog implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "info_id", type = IdType.AUTO)
    private Long infoId;

    private Long tenantId;

    private String username;

    private String ipaddr;

    private String loginLocation;

    private String browser;

    private String os;

    /** 0=成功、1=失败 */
    private String status;

    private String msg;

    private LocalDateTime loginTime;
}
