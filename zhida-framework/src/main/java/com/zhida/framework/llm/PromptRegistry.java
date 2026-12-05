package com.zhida.framework.llm;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;

/**
 * 提示词版本与指纹。
 *
 * <p>为什么需要：日志里只有 scene 时，改了提示词之后再回看"这封简历为什么给 78 分"是无法复现的。
 * 这里给每次调用打两个标记：
 * <ul>
 *   <li>{@code promptVersion}：人工维护的整数，提示词有实质修改时 +1（重大改版改十位）；</li>
 *   <li>{@code promptHash}：messages 拼接后的 SHA-256 前 16 位，能区分"同一版本重复调用"与"悄悄改过文案"。</li>
 * </ul>
 * 注意：版本号不会自动递增，改提示词时必须手动改这张表，否则版本号会失真。
 */
public final class PromptRegistry {

    /** 场景 → 当前提示词版本。修改对应 Prompt 文案时必须同步 +1。 */
    private static final Map<String, Integer> VERSIONS = Map.of(
            LlmScenes.RESUME_PARSE, 2,
            LlmScenes.RESUME_OPTIMIZE, 1,
            LlmScenes.RESUME_SCORE, 3,
            LlmScenes.RESUME_COMMENT, 1,
            LlmScenes.JD_PARSE, 1,
            LlmScenes.RESUME_CLASSIFY, 1,
            // v3：面试官 prompt 拆出流式版（两段式输出）。一次性与流式共用同一版本号，
            // 具体是哪一份由 promptHash 区分
            LlmScenes.INTERVIEW_NEXT, 3,
            LlmScenes.INTERVIEW_REPORT, 2,
            "CONFIG_TEST", 1);

    private PromptRegistry() {
    }

    /** 未登记的场景返回 0，表示"还没有受控版本"，便于在日志里筛出来治理。 */
    public static int version(String scene) {
        return VERSIONS.getOrDefault(scene == null ? "" : scene, 0);
    }

    /** messages 内容拼接的 SHA-256 前 16 位（小写十六进制）。 */
    public static String fingerprint(List<ChatMessage> messages) {
        if (messages == null || messages.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (ChatMessage message : messages) {
            sb.append(message.role()).append(':').append(message.content()).append('\n');
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(sb.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                hex.append(String.format("%02x", digest[i]));
            }
            return hex.toString();
        } catch (Exception e) {
            return null;
        }
    }
}
