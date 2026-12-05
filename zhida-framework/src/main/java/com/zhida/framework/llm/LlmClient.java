package com.zhida.framework.llm;

import java.util.function.Consumer;

/** LLM 客户端统一接口：Mock 与真实实现可互换。 */
public interface LlmClient {

    /** 一次性返回完整结果。 */
    LlmResponse chat(LlmRequest request);

    /**
     * 流式调用：模型每产出一段文本就回调 {@code onDelta}，返回值仍是完整结果（含 token 用量）。
     *
     * <p>默认实现退化为"拿到完整结果后一次性回调"，这样所有实现都天然支持流式接口，
     * 不支持真流式的传输层（自研 HTTP / Mock）不需要写空实现。
     *
     * @param onDelta 增量文本回调，可为 null
     */
    default LlmResponse chatStream(LlmRequest request, Consumer<String> onDelta) {
        LlmResponse response = chat(request);
        if (onDelta != null && response.content() != null) {
            onDelta.accept(response.content());
        }
        return response;
    }
}
