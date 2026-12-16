package com.mt.framework.core;

import com.baomidou.mybatisplus.core.metadata.OrderItem;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 分页与排序白名单。
 *
 * @author shang
 */
class PageQueryTest {

    @Test
    @DisplayName("默认分页：pageNum=1、pageSize=10")
    void defaults() {
        PageQuery query = new PageQuery();
        assertThat(query.resolvePageNum()).isEqualTo(1);
        assertThat(query.resolvePageSize()).isEqualTo(10);
        query.validate();
    }

    @Test
    @DisplayName("分页越界 → A0210")
    void invalidPaging() {
        PageQuery tooBig = new PageQuery();
        tooBig.setPageSize(101);
        assertThatThrownBy(tooBig::validate)
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getErrorCode())
                .isEqualTo(ErrorCode.PAGE_INVALID);

        PageQuery zero = new PageQuery();
        zero.setPageNum(0);
        assertThatThrownBy(zero::validate).isInstanceOf(BizException.class);
    }

    @Test
    @DisplayName("排序白名单共 9 项，含新增的 userCount / costTime / price")
    void whitelistContainsNineColumns() {
        PageQuery query = new PageQuery();
        assertThat(query.sortableColumns())
                .containsExactlyInAnyOrder(
                        "createTime", "updateTime", "orderNum", "roleSort",
                        "loginTime", "operTime", "userCount", "costTime", "price");
    }

    @Test
    @DisplayName("白名单内字段映射为物理列名，方向默认 desc")
    void mapsToPhysicalColumn() {
        PageQuery query = new PageQuery();
        query.setOrderBy("userCount");
        OrderItem item = query.resolveOrderItem();
        assertThat(item).isNotNull();
        assertThat(item.getColumn()).isEqualTo("user_count");
        assertThat(item.isAsc()).isFalse();

        query.setOrderDirection("asc");
        assertThat(query.resolveOrderItem().isAsc()).isTrue();
    }

    @Test
    @DisplayName("非白名单字段静默忽略（返回 null，不抛异常、不拼进 SQL）")
    void unknownColumnIgnored() {
        PageQuery query = new PageQuery();
        query.setOrderBy("password");
        assertThat(query.resolveOrderItem()).isNull();
        // 默认回落 create_time desc
        assertThat(query.resolveOrderItemOrDefault().getColumn()).isEqualTo("create_time");
    }

    @Test
    @DisplayName("SQL 注入尝试被白名单挡掉")
    void injectionRejected() {
        PageQuery query = new PageQuery();
        query.setOrderBy("create_time; DROP TABLE sys_user");
        assertThat(query.resolveOrderItem()).isNull();

        query.setOrderBy("(select 1)");
        assertThat(query.resolveOrderItem()).isNull();

        query.setOrderBy("createTime desc, (select 1)");
        assertThat(query.resolveOrderItem()).isNull();
    }
}
