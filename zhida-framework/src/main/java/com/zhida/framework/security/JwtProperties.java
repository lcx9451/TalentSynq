package com.zhida.framework.security;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "zhida.jwt")
public class JwtProperties {

    /** HS256 密钥，长度必须 >= 32 字符 */
    private String secret = "zhida-ai-local-dev-jwt-secret-key-please-change-32";

    /** 令牌有效期（分钟） */
    private long expireMinutes = 720;
}
