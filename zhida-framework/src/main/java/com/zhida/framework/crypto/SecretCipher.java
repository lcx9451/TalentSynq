package com.zhida.framework.crypto;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 落库敏感字段的对称加解密（AES-256-GCM）。
 *
 * <p>密文格式 {@code enc:v1:<base64(iv||ciphertext||tag)>}；读取时没有该前缀的值按明文处理，
 * 因此历史明文数据无需迁移，下一次保存会自动加密。
 *
 * <p>密钥来自 {@code zhida.crypto.key}（环境变量 {@code ZHIDA_CRYPTO_KEY}）。
 * 一旦轮换密钥，历史密文将无法解密，需要重新录入 —— 这一点必须写进部署文档。
 */
public final class SecretCipher {

    private static final String PREFIX = "enc:v1:";
    private static final String DEFAULT_PASSPHRASE = "zhida-ai-local-dev-crypto-key-please-change";
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private static volatile byte[] keyBytes = sha256(DEFAULT_PASSPHRASE);

    private SecretCipher() {
    }

    /** 应用启动时用配置的密钥覆盖默认值。 */
    public static void init(String passphrase) {
        if (passphrase != null && !passphrase.isBlank()) {
            keyBytes = sha256(passphrase);
        }
    }

    public static boolean isEncrypted(String value) {
        return value != null && value.startsWith(PREFIX);
    }

    public static String encrypt(String plain) {
        if (plain == null || plain.isEmpty()) {
            return plain;
        }
        try {
            byte[] iv = new byte[IV_LENGTH];
            RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(keyBytes, "AES"), new GCMParameterSpec(TAG_BITS, iv));
            byte[] cipherText = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] combined = new byte[iv.length + cipherText.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(cipherText, 0, combined, iv.length, cipherText.length);
            return PREFIX + Base64.getEncoder().encodeToString(combined);
        } catch (Exception e) {
            throw new IllegalStateException("敏感字段加密失败: " + e.getMessage(), e);
        }
    }

    /** 已加密则解密；历史明文原样返回（兼容旧数据）。 */
    public static String decrypt(String value) {
        if (!isEncrypted(value)) {
            return value;
        }
        try {
            byte[] combined = Base64.getDecoder().decode(value.substring(PREFIX.length()));
            byte[] iv = new byte[IV_LENGTH];
            System.arraycopy(combined, 0, iv, 0, IV_LENGTH);
            byte[] cipherText = new byte[combined.length - IV_LENGTH];
            System.arraycopy(combined, IV_LENGTH, cipherText, 0, cipherText.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(keyBytes, "AES"), new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(cipherText), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("敏感字段解密失败（密钥是否变更？）: " + e.getMessage(), e);
        }
    }

    private static byte[] sha256(String text) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
