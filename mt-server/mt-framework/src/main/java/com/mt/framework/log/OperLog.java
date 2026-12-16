package com.mt.framework.log;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 操作日志采集注解。
 * <p>
 * 要求：<b>所有写操作</b>（新增/修改/删除/授权/启停/强制下线）必须标注本注解。
 * <p>
 * 采集失败<b>不影响</b>主流程：异步落库，异常只记 ERROR 日志。
 *
 * @author shang
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface OperLog {

    /** 模块标题，如 "用户管理" */
    String title();

    BusinessType businessType();

    /** 是否记录入参（默认 true，自动脱敏 + 截断 2000） */
    boolean saveParam() default true;

    /** 是否记录出参（默认 false，避免大对象） */
    boolean saveResult() default false;
}
