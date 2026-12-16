package com.mt.admin;

import com.mt.admin.startup.StartupDiagnostics;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 全 profile 真实启动冒烟：mysql / rw / full。
 * 缺少 MySQL 或 Redis 时显式跳过。
 *
 * @author shang
 */
class AllProfilesStartupIT {

    private static final int MYSQL_PORT = 3306;
    private static final int REDIS_PORT = 6379;

    @ParameterizedTest(name = "profile={0} 真实启动")
    @ValueSource(strings = {"mysql", "rw", "full"})
    @DisplayName("部署形态逐个真实启动：上下文/健康/业务调用/横幅 profile")
    void startsAndServes(String profile) throws Exception {
        Assumptions.assumeTrue(tcpOpen(MYSQL_PORT) && tcpOpen(REDIS_PORT),
                "跳过 profile=" + profile + "：需要 MySQL 与 Redis 在 127.0.0.1");

        StartupDiagnostics.reset();

        SpringApplication app = new SpringApplication(MtApplication.class);
        app.setAdditionalProfiles(profile);
        String[] args = new String[]{"--server.port=0"};

        ConfigurableApplicationContext ctx = null;
        try {
            ctx = app.run(args);
            int port = ((ServletWebServerApplicationContext) ctx).getWebServer().getPort();
            assertThat(port).isPositive();

            HttpResponse<String> health = get(port, "/actuator/health");
            assertThat(health.statusCode()).isEqualTo(200);
            assertThat(health.body()).contains("UP");

            HttpResponse<String> captcha = get(port, "/api/auth/captcha");
            assertThat(captcha.statusCode()).isEqualTo(200);
            assertThat(captcha.body()).contains("00000");

            List<String> actual = StartupDiagnostics.activeProfiles();
            assertThat(actual).contains(profile);
            if ("rw".equals(profile)) {
                assertThat(actual).contains("mysql");
            }
            if ("full".equals(profile)) {
                assertThat(actual).contains("mysql", "rw");
            }
        } finally {
            if (ctx != null) {
                ctx.close();
            }
            com.mt.framework.datasource.RwContext.clear();
        }
    }

    private static boolean tcpOpen(int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1", port), 800);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static HttpResponse<String> get(int port, String path) throws Exception {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(15))
                .GET()
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
