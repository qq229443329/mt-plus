package com.mt.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 操作日志（流水表：只增不改，无 update_* / del_flag）。
 *
 * @author shang
 */
@Data
@TableName("sys_oper_log")
public class SysOperLog implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "oper_id", type = IdType.AUTO)
    private Long operId;

    private Long tenantId;

    private String title;

    /** 0=其它、1=新增、2=修改、3=删除、4=授权、5=启停、6=强制下线 */
    private String businessType;

    private String method;

    private String requestMethod;

    private String operName;

    private String deptName;

    private String operUrl;

    private String operIp;

    private String operParam;

    private String jsonResult;

    /** 0=正常、1=异常 */
    private String status;

    private String errorMsg;

    private Long costTime;

    private LocalDateTime operTime;
}
