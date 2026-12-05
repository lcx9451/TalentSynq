package com.zhida.framework.text;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 简历文本脱敏：投递给外部大模型之前抹掉手机号、邮箱、身份证号。
 *
 * <p>采用"保形脱敏"（保留首尾、中间打码）：模型仍然能理解"这里有联系方式"，
 * 但拿不到原值；需要回填的字段（如解析结果里的手机号）再从原文本地正则取回。
 */
public final class PiiMasker {

    private static final Pattern ID_CARD = Pattern.compile("(?<![0-9A-Za-z])(\\d{17}[\\dXx])(?![0-9A-Za-z])");
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)(1[3-9]\\d{9})(?!\\d)");
    private static final Pattern EMAIL = Pattern.compile("([A-Za-z0-9._%+\\-]{1,64})@([A-Za-z0-9.\\-]+\\.[A-Za-z]{2,})");

    private PiiMasker() {
    }

    /** 脱敏手机号、邮箱、身份证号；null/空串原样返回。 */
    public static String mask(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String result = ID_CARD.matcher(text).replaceAll(m -> maskIdCard(m.group(1)));
        result = PHONE.matcher(result).replaceAll(m -> maskPhone(m.group(1)));
        result = EMAIL.matcher(result).replaceAll(m -> maskEmail(m.group(1), m.group(2)));
        return result;
    }

    /** 取正文中第一个手机号（用于从原文回填，不参与外发）。 */
    public static String firstPhone(String text) {
        if (text == null) {
            return null;
        }
        Matcher matcher = PHONE.matcher(text);
        return matcher.find() ? matcher.group(1) : null;
    }

    /** 取正文中第一个邮箱（用于从原文回填，不参与外发）。 */
    public static String firstEmail(String text) {
        if (text == null) {
            return null;
        }
        Matcher matcher = EMAIL.matcher(text);
        return matcher.find() ? matcher.group(1) + "@" + matcher.group(2) : null;
    }

    private static String maskPhone(String phone) {
        return phone.substring(0, 3) + "****" + phone.substring(7);
    }

    private static String maskIdCard(String id) {
        return id.substring(0, 6) + "********" + id.substring(14);
    }

    private static String maskEmail(String local, String domain) {
        String head = local.length() <= 2 ? local.substring(0, 1) : local.substring(0, 2);
        return head + "***@" + domain;
    }
}
