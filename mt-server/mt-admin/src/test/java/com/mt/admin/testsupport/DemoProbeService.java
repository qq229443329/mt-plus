package com.mt.admin.testsupport;

import com.baomidou.dynamic.datasource.annotation.DS;
import com.baomidou.dynamic.datasource.toolkit.DynamicDataSourceContextHolder;
import com.mt.demo.mapper.DemoProbeMapper;
import org.springframework.stereotype.Service;

/**
 * 模块独立库探针 Service（仅测试）。
 * <p>
 * 显式 {@code push("demo")} / {@code poll}，与 {@code @DS("demo")} 走<b>同一套</b>
 * {@link DynamicDataSourceContextHolder} 机制，但去掉了"注解是否被 AOP 织入"这一不确定性
 * 使本用例的判定目标唯一：<b>逻辑库键不存在时的降级语义</b>。
 * <p>
 * 生产代码的 {@code @DS} 应标在 Service 实现方法上，此处保留注解仅为
 * 演示"同类 Bean"；实际生效的是显式的 push/poll。
 *
 * @author shang
 */
@Service
@DS("demo")
public class DemoProbeService {

    private final DemoProbeMapper demoProbeMapper;

    public DemoProbeService(DemoProbeMapper demoProbeMapper) {
        this.demoProbeMapper = demoProbeMapper;
    }

    public int countProducts() {
        DynamicDataSourceContextHolder.push("demo");
        try {
            return demoProbeMapper.countProducts();
        } finally {
            DynamicDataSourceContextHolder.poll();
        }
    }
}
