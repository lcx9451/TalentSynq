package com.zhida.framework.llm;

/** LLM 调用场景常量（用于日志统计与 Mock 分流）。 */
public final class LlmScenes {

    private LlmScenes() {
    }

    public static final String RESUME_PARSE = "RESUME_PARSE";
    public static final String RESUME_OPTIMIZE = "RESUME_OPTIMIZE";
    public static final String RESUME_SCORE = "RESUME_SCORE";
    public static final String RESUME_COMMENT = "RESUME_COMMENT";
    public static final String JD_PARSE = "JD_PARSE";
    public static final String RESUME_CLASSIFY = "RESUME_CLASSIFY";
    public static final String INTERVIEW_NEXT = "INTERVIEW_NEXT";
    public static final String INTERVIEW_POINTS = "INTERVIEW_POINTS";
    public static final String INTERVIEW_REPORT = "INTERVIEW_REPORT";
}
