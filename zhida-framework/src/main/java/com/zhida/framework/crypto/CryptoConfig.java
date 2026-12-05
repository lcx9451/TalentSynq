package com.zhida.framework.crypto;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

/** 启动时把配置里的密钥注入 {@link SecretCipher}。 */
@Configuration
public class CryptoConfig {

    public CryptoConfig(@Value("${zhida.crypto.key:}") String key) {
        if (StringUtils.hasText(key)) {
            SecretCipher.init(key);
        }
    }
}
