package com.zhida.interview.service;

/**
 * 面试流式输出切分器：把"自然语言点评 + {@code ###JSON} + 结构化 JSON"的模型输出，
 * 切成"能立刻给用户看的前半段"和"给后端落库的后半段"。
 *
 * <p>逐块喂进来（{@link #accept}），只返回可以安全展示的新增文本：一旦遇见分隔符就
 * 停止下发展示内容，避免把 JSON 里的大括号、字段名喷到对话框上。
 *
 * <p>为什么要保留 {@code len(marker)-1} 个字符不立即下发：分隔符可能正好被切在两个 chunk
 * 之间（"##" + "#JSON"），先推出去就收不回来了。
 */
final class InterviewAnswerStream {

    /** 两年段之间的分隔行。选它是因为 JSON 里不可能自然出现。 */
    static final String MARKER = "###JSON";

    private final StringBuilder all = new StringBuilder();
    private int pushed;
    private boolean jsonStarted;

    /** 喂入一个增量块，返回可以立刻展示的新文本（可能为空串）。 */
    String accept(String delta) {
        if (delta == null || delta.isEmpty()) {
            return "";
        }
        all.append(delta);
        if (jsonStarted) {
            return "";
        }
        int idx = all.indexOf(MARKER);
        if (idx >= 0) {
            jsonStarted = true;
            return slice(Math.min(idx, all.length()));
        }
        // 尾部可能是分隔符的前缀，先留着
        int safeEnd = Math.max(pushed, all.length() - (MARKER.length() - 1));
        return slice(safeEnd);
    }

    /** 流结束时把还没下发的展示文本补齐（模型没输出分隔符时就是全部内容）。 */
    String flush() {
        if (jsonStarted) {
            return "";
        }
        int idx = all.indexOf(MARKER);
        return slice(idx >= 0 ? idx : all.length());
    }

    /** 完整输出里分隔符之前的点评文本（去掉首尾空白）。 */
    String reviewText() {
        int idx = all.indexOf(MARKER);
        String text = idx >= 0 ? all.substring(0, idx) : all.toString();
        return text.strip();
    }

    /** 分隔符之后的 JSON 文本；没有分隔符时返回空串。 */
    String jsonPart() {
        int idx = all.indexOf(MARKER);
        return idx >= 0 ? all.substring(idx + MARKER.length()).strip() : "";
    }

    private String slice(int end) {
        if (end <= pushed) {
            return "";
        }
        String out = all.substring(pushed, end);
        pushed = end;
        return out;
    }
}
