package com.mt.demo.service;

import com.baomidou.dynamic.datasource.annotation.DS;
import com.mt.demo.entity.DemoProduct;
import com.mt.demo.mapper.DemoProductMapper;
import com.mt.framework.tenant.IgnoreTenant;
import org.springframework.stereotype.Service;

/**
 * 跨租户存在性探测（demo 模块版）。
 * <p>
 * 必须<b>同时</b>满足两个条件：
 * <ol>
 * <li>{@code @DS("demo")} —— 探测的是 <b>demo 库</b>里的 {@code demo_product}，不是 master；</li>
 * <li>{@code @IgnoreTenant(internalProbe = true)} —— 跨租户读取，仅用于判定 {@code A0302}。</li>
 * </ol>
 * 单独成 Bean 的原因：AOP 注解在同类自调用时不生效。
 *
 * @author shang
 */
@Service
@DS("demo")
public class DemoProductProbeService {

    private final DemoProductMapper mapper;

    public DemoProductProbeService(DemoProductMapper mapper) {
        this.mapper = mapper;
    }

    @IgnoreTenant(internalProbe = true)
    public DemoProduct findAnyTenant(long productId) {
        return mapper.selectByIdIgnoreTenant(productId);
    }
}
