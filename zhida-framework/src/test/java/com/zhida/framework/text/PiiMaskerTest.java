package com.zhida.framework.text;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 外发简历文本脱敏：手机号/邮箱/身份证号必须被打码，且能取回原值用于本地回填。 */
class PiiMaskerTest {

    @Test
    void masksPhone() {
        assertEquals("联系电话：138****8000", PiiMasker.mask("联系电话：13800138000"));
    }

    @Test
    void masksEmail() {
        assertEquals("邮箱：zh***@example.com", PiiMasker.mask("邮箱：zhangsan@example.com"));
    }

    @Test
    void masksShortEmailLocalPart() {
        assertEquals("a***@qq.com", PiiMasker.mask("a@qq.com"));
    }

    @Test
    void masksIdCard() {
        assertEquals("身份证：110101********123X", PiiMasker.mask("身份证：11010119900307123X"));
    }

    @Test
    void keepsNumbersThatAreNotPii() {
        String text = "2024 年订单量 3000，QPS 1200，工号 123456";
        assertEquals(text, PiiMasker.mask(text));
    }

    @Test
    void masksInsideLongText() {
        String text = "我叫张三，电话 13912345678，邮箱 zs@corp.cn，曾就职于某公司。";
        String masked = PiiMasker.mask(text);
        assertTrue(masked.contains("139****5678"));
        assertTrue(masked.contains("z***@corp.cn"));
        assertTrue(masked.contains("曾就职于某公司"));
    }

    @Test
    void extractsOriginalContact() {
        String text = "电话 13912345678，邮箱 zs@corp.cn";
        assertEquals("13912345678", PiiMasker.firstPhone(text));
        assertEquals("zs@corp.cn", PiiMasker.firstEmail(text));
        assertNull(PiiMasker.firstPhone("没有号码"));
    }

    @Test
    void handlesNullAndBlank() {
        assertNull(PiiMasker.mask(null));
        assertEquals("", PiiMasker.mask(""));
    }
}
