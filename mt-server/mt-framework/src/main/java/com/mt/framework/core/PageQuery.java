package com.mt.framework.core;

import com.baomidou.mybatisplus.core.metadata.OrderItem;
import lombok.Data;

import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 分页请求参数。
 * <p>
 * pageNum 默认 1（≥1）、pageSize 默认 10（1–100），越界统一 {@code A0210}。
 * <p>
 * <b>排序白名单</b>（防 SQL 注入的唯一手段）：只接受下表中的 camelCase 逻辑名
 * 映射为物理列名后再拼进 ORDER BY；<b>非白名单字段静默忽略、不报错</b>。
 * 严禁把 {@code orderBy} 原样拼进 SQL。
 * <p>
 * 白名单最终清单：
 * <pre>
 * createTime -> create_time 列表默认倒序
 * updateTime -> update_time
 * orderNum -> order_num 部门/菜单
 * roleSort -> role_sort 角色
 * loginTime -> login_time 登录日志
 * operTime -> oper_time 操作日志
 * userCount -> user_count 租户列表（Mapper 中聚合子查询须别名为 user_count）
 * costTime -> cost_time 操作日志耗时
 * price -> price 示例商品
 * </pre>
 *
 * @author shang
 */
@Data
public class PageQuery implements Serializable {

    private static final long serialVersionUID = 1L;

    public static final int DEFAULT_PAGE_NUM = 1;
    public static final int DEFAULT_PAGE_SIZE = 10;
    public static final int MAX_PAGE_SIZE = 100;

    /** 逻辑名（camelCase）→ 物理列名（snake_case）。唯一允许进入 ORDER BY 的列集合。 */
    public static final Map<String, String> SORT_WHITELIST;

    static {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("createTime", "create_time");
        map.put("updateTime", "update_time");
        map.put("orderNum", "order_num");
        map.put("roleSort", "role_sort");
        map.put("loginTime", "login_time");
        map.put("operTime", "oper_time");
        map.put("userCount", "user_count");
        map.put("costTime", "cost_time");
        map.put("price", "price");
        SORT_WHITELIST = Map.copyOf(map);
    }

    private Integer pageNum;
    private Integer pageSize;

    /** 排序字段（逻辑名，如 createTime）；非白名单值被忽略 */
    private String orderBy;

    /** asc / desc，默认 desc */
    private String orderDirection;

    public int resolvePageNum() {
        return pageNum == null ? DEFAULT_PAGE_NUM : pageNum;
    }

    public int resolvePageSize() {
        return pageSize == null ? DEFAULT_PAGE_SIZE : pageSize;
    }

    public void validate() {
        int num = resolvePageNum();
        int size = resolvePageSize();
        if (num < 1) {
            throw new BizException(ErrorCode.PAGE_INVALID, "页码需大于等于 1");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new BizException(ErrorCode.PAGE_INVALID, "每页条数需在 1–100 之间");
        }
    }

    public boolean isAsc() {
        return "asc".equalsIgnoreCase(orderDirection == null ? "" : orderDirection.trim());
    }

    /**
     * 解析为 MyBatis-Plus 排序项。
     *
     * @return 白名单内的排序项；{@code orderBy} 为空或不在白名单时返回 {@code null}（静默忽略）
     */
    public OrderItem resolveOrderItem() {
        if (orderBy == null || orderBy.isBlank()) {
            return null;
        }
        String column = SORT_WHITELIST.get(orderBy.trim());
        if (column == null) {
            return null;
        }
        return isAsc() ? OrderItem.asc(column) : OrderItem.desc(column);
    }

    /** 便捷：默认排序（创建时间倒序），白名单非法时回落 */
    public OrderItem resolveOrderItemOrDefault() {
        OrderItem item = resolveOrderItem();
        return item != null ? item : OrderItem.desc("create_time");
    }

    public List<String> sortableColumns() {
        return List.copyOf(SORT_WHITELIST.keySet());
    }
}
