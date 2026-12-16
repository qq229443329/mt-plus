package com.mt.demo.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.mt.demo.entity.DemoProduct;
import com.mt.framework.security.DataScope;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 示例商品 Mapper。
 * <p>
 * <b>不标 {@code @DS}</b>：按 Q-G3-04 裁决，{@code @DS} 统一标在 Service 实现方法上
 * （Mapper 是 MyBatis 生成的代理 Bean，AOP 织入不可靠）。
 * <p>
 * 数据范围声明：{@code deptColumn="dept_id"} 支撑 2/3/4，{@code userColumn="create_by"} 支撑 5。
 *
 * @author shang
 */
@Mapper
public interface DemoProductMapper extends BaseMapper<DemoProduct> {

    @DataScope(table = "demo_product", deptColumn = "dept_id", userColumn = "create_by")
    @Select("""
            <script>
            SELECT product_id, tenant_id, product_code, product_name, dept_id, price, stock, status,
                   remark, create_by, create_time, del_flag
            FROM demo_product
            WHERE del_flag = '0'
            <if test="q.productCode != null and q.productCode != ''">AND product_code LIKE CONCAT('%', #{q.productCode}, '%')</if>
            <if test="q.productName != null and q.productName != ''">AND product_name LIKE CONCAT('%', #{q.productName}, '%')</if>
            <if test="q.status != null and q.status != ''">AND status = #{q.status}</if>
            ORDER BY create_time DESC, product_id
            </script>
            """)
    IPage<DemoProduct> selectPageInScope(IPage<DemoProduct> page, @Param("q") com.mt.demo.dto.DemoProductDtos.Query q);

    /** 归属校验：租户 + 数据范围 */
    @DataScope(table = "demo_product", deptColumn = "dept_id", userColumn = "create_by")
    @Select("""
            SELECT product_id, tenant_id, product_code, product_name, dept_id, price, stock, status,
                   remark, create_by, create_time, del_flag
            FROM demo_product WHERE product_id = #{id} AND del_flag = '0'
            """)
    DemoProduct selectByIdInScope(@Param("id") long id);

    /** 仅租户（不带数据范围），用于区分 A0304 */
    @Select("""
            SELECT product_id, tenant_id, product_code, product_name, dept_id, price, stock, status,
                   remark, create_by, create_time, del_flag
            FROM demo_product WHERE product_id = #{id} AND del_flag = '0'
            """)
    DemoProduct selectByIdInTenant(@Param("id") long id);

    /** 忽略租户（跨租户探测，调用方用 @IgnoreTenant 包裹） */
    @Select("""
            SELECT product_id, tenant_id, product_code, product_name, dept_id, price, stock, status,
                   remark, create_by, create_time, del_flag
            FROM demo_product WHERE product_id = #{id} AND del_flag = '0'
            """)
    DemoProduct selectByIdIgnoreTenant(@Param("id") long id);

    /** 逻辑删除：改写 product_code 后缀 + 置 del_flag=2（C-02） */
    @Update("""
            UPDATE demo_product SET product_code = #{deletedCode}, del_flag = '2', update_time = NOW()
            WHERE product_id = #{productId} AND del_flag = '0'
            """)
    int logicalDelete(@Param("productId") long productId, @Param("deletedCode") String deletedCode);

    /**
     * 诊断：当前连接所在库名（MySQL: DATABASE()）。
     * <p>
     * 仅用于验证 {@code @DS("demo")} 是否真的切到 demo 库（B4 冒烟证据），不对外暴露为业务接口。
     */
    @Select("SELECT DATABASE()")
    String currentDatabase();
}
