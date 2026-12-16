package com.mt.framework.log;

/**
 * 操作日志业务类型。
 *
 * @author shang
 */
public enum BusinessType {

    /** 0=其它 */
    OTHER("0"),
    /** 1=新增 */
    INSERT("1"),
    /** 2=修改 */
    UPDATE("2"),
    /** 3=删除 */
    DELETE("3"),
    /** 4=授权 */
    GRANT("4"),
    /** 5=启停 */
    STATUS("5"),
    /** 6=强制下线 */
    FORCE_LOGOUT("6");

    private final String code;

    BusinessType(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }
}
