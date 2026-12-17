package com.mt.admin;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.metrics.buffering.BufferingApplicationStartup;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * 应用入口（mt-admin）。
 * <p>
 * 扫描范围 {@code com.mt}：framework（内核）+ system（系统功能）+ demo（接入示例）。
 *
 * @author shang
 */
@EnableAsync
@SpringBootApplication(scanBasePackages = "com.mt")
@MapperScan({"com.mt.system.mapper", "com.mt.demo.mapper"})
public class MtApplication {

    public static void main(String[] args) {
        SpringApplication application = new SpringApplication(MtApplication.class);
        application.setApplicationStartup(new BufferingApplicationStartup(2048));
        application.run(args);
        System.out.println("(♥◠‿◠)ﾉﾞ  启动成功   ლ(´ڡ`ლ)ﾞ  ");
    }
}
