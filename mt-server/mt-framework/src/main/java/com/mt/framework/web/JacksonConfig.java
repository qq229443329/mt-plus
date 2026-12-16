package com.mt.framework.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.ext.javatime.deser.LocalDateTimeDeserializer;
import tools.jackson.databind.ext.javatime.ser.LocalDateTimeSerializer;
import tools.jackson.databind.module.SimpleModule;

import java.text.SimpleDateFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * JSON 约定：时间统一 {@code yyyy-MM-dd HH:mm:ss}（Asia/Shanghai）；
 * 空值字段<b>不省略</b>，前端可稳定判空。
 * <p>
 * Spring Boot 4 起默认使用 Jackson 3（{@code tools.jackson}），自定义入口由
 * {@code Jackson2ObjectMapperBuilderCustomizer} 改为 {@link JsonMapperBuilderCustomizer}。
 *
 * @author shang
 */
@Configuration
public class JacksonConfig {

    public static final String DATE_TIME_PATTERN = "yyyy-MM-dd HH:mm:ss";

    @Bean
    public JsonMapperBuilderCustomizer mtrbacJacksonCustomizer() {
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern(DATE_TIME_PATTERN);
        return builder -> {
            SimpleModule module = new SimpleModule("mt-jackson");
            module.addSerializer(LocalDateTime.class, new LocalDateTimeSerializer(formatter));
            module.addDeserializer(LocalDateTime.class, new LocalDateTimeDeserializer(formatter));
            builder.addModule(module);
            builder.changeDefaultPropertyInclusion(
                    inclusion -> inclusion.withValueInclusion(JsonInclude.Include.ALWAYS));
            builder.defaultDateFormat(new SimpleDateFormat(DATE_TIME_PATTERN));
        };
    }
}
