package com.zhida.framework.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** 从模型输出中稳健地提取 JSON 对象（容忍代码块、前后缀文本）。 */
public final class LlmJsonUtil {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private LlmJsonUtil() {
    }

    public static JsonNode extractJson(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new LlmException("模型输出为空");
        }
        String text = raw.trim();
        // 去掉 markdown 代码块围栏
        if (text.startsWith("```")) {
            int firstNewline = text.indexOf('\n');
            if (firstNewline >= 0) {
                text = text.substring(firstNewline + 1);
            }
            int fenceEnd = text.lastIndexOf("```");
            if (fenceEnd >= 0) {
                text = text.substring(0, fenceEnd);
            }
            text = text.trim();
        }
        // 直接尝试
        try {
            return MAPPER.readTree(text);
        } catch (Exception ignored) {
            // fall through
        }
        // 提取首个平衡的 {...}
        int start = text.indexOf('{');
        while (start >= 0) {
            int depth = 0;
            boolean inString = false;
            boolean escaped = false;
            for (int i = start; i < text.length(); i++) {
                char c = text.charAt(i);
                if (escaped) {
                    escaped = false;
                    continue;
                }
                if (c == '\\') {
                    escaped = true;
                    continue;
                }
                if (c == '"') {
                    inString = !inString;
                    continue;
                }
                if (inString) {
                    continue;
                }
                if (c == '{') {
                    depth++;
                } else if (c == '}') {
                    depth--;
                    if (depth == 0) {
                        String candidate = text.substring(start, i + 1);
                        try {
                            return MAPPER.readTree(candidate);
                        } catch (Exception ignored2) {
                            break;
                        }
                    }
                }
            }
            start = text.indexOf('{', start + 1);
        }
        throw new LlmException("无法从模型输出中解析 JSON: " + text.substring(0, Math.min(200, text.length())));
    }

    public static <T> T parse(String raw, Class<T> type) {
        try {
            return MAPPER.treeToValue(extractJson(raw), type);
        } catch (LlmException e) {
            throw e;
        } catch (Exception e) {
            throw new LlmException("JSON 反序列化失败: " + e.getMessage(), e);
        }
    }
}
