package com.zhida.framework.llm;

/** LLM 调用失败。retryable=true 表示网络/超时/响应结构异常等瞬时错误，上层可安全重试。 */
public class LlmException extends RuntimeException {

    private final boolean retryable;

    public LlmException(String message) {
        this(message, false);
    }

    public LlmException(String message, Throwable cause) {
        this(message, cause, false);
    }

    public LlmException(String message, boolean retryable) {
        super(message);
        this.retryable = retryable;
    }

    public LlmException(String message, Throwable cause, boolean retryable) {
        super(message, cause);
        this.retryable = retryable;
    }

    public boolean isRetryable() {
        return retryable;
    }
}
