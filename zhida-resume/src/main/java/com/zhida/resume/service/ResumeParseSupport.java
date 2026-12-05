package com.zhida.resume.service;

import com.zhida.framework.text.PiiMasker;
import com.zhida.resume.dto.ResumeDtos.ParseResult;

import java.util.Objects;

/**
 * 解析结果与原始文本之间的联系方式回填。
 *
 * <p>发给模型的简历文本已脱敏，模型返回的手机号/邮箱会是 {@code 138****8000} 这种形态；
 * 这里用原文本地正则取回真实值，保证"外部模型看不到联系方式，但库里存的是真的"。
 */
public final class ResumeParseSupport {

    private ResumeParseSupport() {
    }

    public static ParseResult restoreContact(ParseResult parsed, String originalText) {
        if (parsed == null) {
            return null;
        }
        String phone = isMasked(parsed.phone()) ? PiiMasker.firstPhone(originalText) : parsed.phone();
        String email = isMasked(parsed.email()) ? PiiMasker.firstEmail(originalText) : parsed.email();
        if (Objects.equals(phone, parsed.phone()) && Objects.equals(email, parsed.email())) {
            return parsed;
        }
        return new ParseResult(parsed.name(), phone, email, parsed.intendedPosition(), parsed.summary(),
                parsed.skills(), parsed.educations(), parsed.works(), parsed.projects());
    }

    /** 模型返回的是打码值（或空），需要用原文回填。 */
    private static boolean isMasked(String value) {
        return value == null || value.isBlank() || value.contains("***");
    }
}
