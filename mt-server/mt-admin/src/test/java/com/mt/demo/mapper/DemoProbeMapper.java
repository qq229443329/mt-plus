package com.mt.demo.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 模块独立库探针 Mapper（<b>仅测试</b>）：库键由 {@code DemoProbeService} 上的
 * {@code @DS("demo")} 决定，用于验证"模块库未配置 → 503 A0110"（Q-G3-02）。
 *
 * @author shang
 */
@Mapper
public interface DemoProbeMapper {

    @Select("SELECT COUNT(*) FROM demo_product")
    int countProducts();
}
