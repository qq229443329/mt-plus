package com.mt.framework.mybatis;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mt.framework.security.DataScope;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.apache.ibatis.annotations.Mapper;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.annotation.Order;
import org.springframework.core.GenericTypeResolver;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 数据范围注解注册表（启动期扫描，handler O(1) 查表）。
 * <p>
 * 为什么用类路径扫描而不是遍历 Bean：MyBatis 的 Mapper 是 JDK 动态代理
 * 通过代理对象拿不到接口上的注解；直接扫接口 + {@code BaseMapper<T>} 泛型反解实体表最可靠。
 * <p>
 * MappedStatement ID 格式与 MyBatis 一致：{@code 接口全限定名.方法名}。
 *
 * @author shang
 */
@Slf4j
@Component
@Order(10)
public class DataScopeRegistry implements ApplicationRunner {

    private final DataScopeProperties properties;

    @Getter
    private final Map<String, DataScopeMeta> registry = new ConcurrentHashMap<>();

    public DataScopeRegistry(DataScopeProperties properties) {
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        scan();
    }

    /** 供测试直接调用（不依赖 Spring 生命周期） */
    public void scan() {
        registry.clear();
        // 关键：默认实现会跳过接口（isCandidateComponent 要求 concrete/abstract class），
        // 而 MyBatis Mapper 全是接口 → 必须覆写为"接受接口"，否则 @DataScope 永远注册不上。
        ClassPathScanningCandidateComponentProvider provider =
                new ClassPathScanningCandidateComponentProvider(false) {
                    @Override
                    protected boolean isCandidateComponent(
                            org.springframework.beans.factory.annotation.AnnotatedBeanDefinition beanDefinition) {
                        return true;
                    }
                };
        provider.addIncludeFilter(new AnnotationTypeFilter(Mapper.class));

        for (String pkg : properties.getMapperPackages()) {
            if (pkg == null || pkg.isBlank()) {
                continue;
            }
            for (BeanDefinition definition : provider.findCandidateComponents(pkg.trim())) {
                Class<?> mapperInterface;
                try {
                    mapperInterface = Class.forName(definition.getBeanClassName());
                } catch (ClassNotFoundException e) {
                    log.warn("数据范围扫描跳过（类不可加载）：{}", definition.getBeanClassName());
                    continue;
                }
                registerMapper(mapperInterface);
            }
        }
        log.info("数据范围注解注册完成：{} 个方法", registry.size());
    }

    private void registerMapper(Class<?> mapperInterface) {
        Class<?> entityType = GenericTypeResolver.resolveTypeArgument(mapperInterface, BaseMapper.class);
        String entityTable = entityType == null ? null : tableNameOf(entityType);

        for (Method method : mapperInterface.getMethods()) {
            DataScope dataScope = AnnotatedElementUtils.findMergedAnnotation(method, DataScope.class);
            if (dataScope == null) {
                continue;
            }
            String targetTable = dataScope.table().isBlank() ? entityTable : dataScope.table();
            if (targetTable == null || targetTable.isBlank()) {
                throw new IllegalStateException("@DataScope 无法确定目标表："
                        + mapperInterface.getName() + "#" + method.getName()
                        + "（Mapper 未实现 BaseMapper<T> 且注解未声明 table）");
            }
            String msId = mapperInterface.getName() + "." + method.getName();
            registry.put(msId, new DataScopeMeta(msId, targetTable,
                    dataScope.deptColumn(), dataScope.userColumn(),
                    dataScope.tableAlias(), dataScope.ignoreWhenNoRole()));
            log.debug("注册数据范围：msId={}, table={}, deptColumn={}, userColumn={}",
                    msId, targetTable, dataScope.deptColumn(), dataScope.userColumn());
        }
    }

    private String tableNameOf(Class<?> entityType) {
        com.baomidou.mybatisplus.annotation.TableName annotation =
                AnnotatedElementUtils.findMergedAnnotation(
                        entityType, com.baomidou.mybatisplus.annotation.TableName.class);
        if (annotation != null && !annotation.value().isBlank()) {
            return annotation.value();
        }
        // 无 @TableName 时按 MP 默认驼峰转下划线
        String simple = entityType.getSimpleName();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < simple.length(); i++) {
            char c = simple.charAt(i);
            if (Character.isUpperCase(c) && i > 0) {
                sb.append('_');
            }
            sb.append(Character.toLowerCase(c));
        }
        return sb.toString();
    }

    /** 按 MappedStatement ID 解析；未声明返回 null */
    public DataScopeMeta resolve(String msId) {
        return msId == null ? null : registry.get(msId);
    }

    /** 全部已注册元数据（供 F-62 启动期列校验） */
    public List<DataScopeMeta> all() {
        return new ArrayList<>(registry.values());
    }
}
