package com.zhida.framework.crypto;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** api_key 落库加密：密文可逆、带版本前缀、历史明文可兼容读取。 */
class SecretCipherTest {

    @Test
    void encryptThenDecrypt() {
        String plain = "sk-af4c0e1f9b7d4b2a8c6d5e4f3a2b1c0d70bc";
        String cipher = SecretCipher.encrypt(plain);
        assertTrue(cipher.startsWith("enc:v1:"));
        assertFalse(cipher.contains(plain));
        assertEquals(plain, SecretCipher.decrypt(cipher));
    }

    @Test
    void sameInputProducesDifferentCipher() {
        assertNotEquals(SecretCipher.encrypt("sk-same"), SecretCipher.encrypt("sk-same"));
    }

    @Test
    void legacyPlaintextPassesThrough() {
        assertEquals("sk-legacy-plain-key", SecretCipher.decrypt("sk-legacy-plain-key"));
        assertFalse(SecretCipher.isEncrypted("sk-legacy-plain-key"));
    }

    @Test
    void handlesNullAndEmpty() {
        assertNull(SecretCipher.encrypt(null));
        assertEquals("", SecretCipher.encrypt(""));
        assertNull(SecretCipher.decrypt(null));
    }

    @Test
    void chineseAndSymbolsSurvive() {
        String plain = "key-中文-!@#$%^&*()_+";
        assertEquals(plain, SecretCipher.decrypt(SecretCipher.encrypt(plain)));
    }
}
