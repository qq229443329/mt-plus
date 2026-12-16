package com.mt.framework.datasource;

import com.baomidou.dynamic.datasource.toolkit.DynamicDataSourceContextHolder;

import java.util.function.Supplier;

/**
 * 系统库（{@code master}）访问守卫。
 * <p>
 * <b>问题</b>：{@code @DS("demo")} 是 ThreadLocal，作用域内<b>所有</b> SQL 都会被路由到 demo 库。
 * 而框架自身在 SQL 执行期间要读 {@code sys_*} 表（例如数据权限拦截器要算"用户有哪些启用角色"）
 * 一旦处于模块库作用域，就会去 demo 库找 {@code sys_user_role} → <b>表不存在</b>。
 * <p>
 * <b>实测证据</b>（ 真实 MySQL 冒烟）：
 * {@code Table 'mtrbac_demo.sys_user_role' doesn't exist}
 * 触发链 {@code DemoProductService.page(@DS("demo")) → DataPermissionInterceptor → DataScopeService
 * → SysRoleMapper.selectRolesByUser}。
 * <p>
 * <b>解法</b>：框架内部的 {@code sys_*} 读取一律经本类包裹，显式 push {@code master}，用完 poll 还原。
 * 业务代码不需要（也不应该）关心——这正是"权限内核与数据源解耦"的落点。
 *
 * @author shang
 */
public final class SystemDs {

    public static final String MASTER = "master";

    private SystemDs() {
    }

    /** 在 master 逻辑库上执行（若当前已在 master 或无作用域，则零开销直通） */
    public static <T> T call(Supplier<T> action) {
        String current = DynamicDataSourceContextHolder.peek();
        boolean needPush = current != null && !MASTER.equals(current);
        if (needPush) {
            DynamicDataSourceContextHolder.push(MASTER);
        }
        try {
            return action.get();
        } finally {
            if (needPush) {
                DynamicDataSourceContextHolder.poll();
            }
        }
    }

    public static void run(Runnable action) {
        call(() -> {
            action.run();
            return null;
        });
    }
}
