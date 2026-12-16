package com.mt.framework.security;

import com.mt.framework.cache.CacheStore;
import com.mt.framework.core.MtConstants;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;

/**
 * 图形验证码。
 * <p>
 * 规则：4 位、字符集排除易混淆字符 {@code 0O1IL}、有效期 120 秒、<b>一次性</b>
 * 大小写不敏感；{@code captcha.enabled=false} 时接口仍返回成功但 {@code enabled=false}。
 *
 * @author shang
 */
@Slf4j
@Service
public class CaptchaService {

    /** 排除 0/O/1/I/L 的字符集 */
    private static final char[] ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ".toCharArray();

    private static final int WIDTH = 120;
    private static final int HEIGHT = 40;
    private static final int CODE_LENGTH = 4;

    private final CacheStore cache;
    private final AuthProperties props;
    private final SecureRandom random = new SecureRandom();

    public CaptchaService(CacheStore cache, AuthProperties props) {
        this.cache = cache;
        this.props = props;
    }

    public record Captcha(String captchaKey, String captchaImage, boolean enabled, int expireSeconds) {
    }

    private static String key(String captchaKey) {
        return MtConstants.KEY_PREFIX + "captcha:" + captchaKey;
    }

    public Captcha generate() {
        if (!props.isCaptchaEnabled()) {
            return new Captcha(null, null, false, 0);
        }
        StringBuilder code = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            code.append(ALPHABET[random.nextInt(ALPHABET.length)]);
        }
        String captchaKey = java.util.UUID.randomUUID().toString();
        cache.set(key(captchaKey), code.toString(), Duration.ofSeconds(props.getCaptchaTtlSeconds()));
        String image = render(code.toString());
        return new Captcha(captchaKey, image, true, props.getCaptchaTtlSeconds());
    }

    /**
     * 校验并立即失效（一次性）。返回 true 表示校验通过。
     */
    public boolean validate(String captchaKey, String captchaCode) {
        if (!props.isCaptchaEnabled()) {
            return true;
        }
        if (captchaKey == null || captchaKey.isBlank() || captchaCode == null || captchaCode.isBlank()) {
            return false;
        }
        String expected = cache.get(key(captchaKey));
        // 一次性：无论成功失败都立即删除
        cache.delete(key(captchaKey));
        if (expected == null) {
            return false;
        }
        return expected.equalsIgnoreCase(captchaCode.trim());
    }

    public boolean enabled() {
        return props.isCaptchaEnabled();
    }

    private String render(String code) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(245, 247, 250));
            g.fillRect(0, 0, WIDTH, HEIGHT);

            // 干扰线
            g.setStroke(new BasicStroke(1.2f));
            for (int i = 0; i < 6; i++) {
                g.setColor(new Color(150 + random.nextInt(90), 150 + random.nextInt(90), 150 + random.nextInt(90)));
                g.drawLine(random.nextInt(WIDTH), random.nextInt(HEIGHT),
                        random.nextInt(WIDTH), random.nextInt(HEIGHT));
            }

            // 字符
            g.setFont(new Font("SansSerif", Font.BOLD, 26));
            for (int i = 0; i < code.length(); i++) {
                g.setColor(new Color(30 + random.nextInt(120), 30 + random.nextInt(120), 30 + random.nextInt(120)));
                double theta = (random.nextDouble() - 0.5) * 0.5;
                int x = 14 + i * 26;
                int y = 29 + random.nextInt(5) - 2;
                g.rotate(theta, x, y);
                g.drawString(String.valueOf(code.charAt(i)), x, y);
                g.rotate(-theta, x, y);
            }
        } finally {
            g.dispose();
        }
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (IOException e) {
            log.error("验证码图片生成失败", e);
            return null;
        }
    }
}
