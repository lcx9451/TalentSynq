package com.zhida.framework.llm;

/**
 * 调用传输层：把"消息怎么发出去"和"发出去之后怎么记账"分开。
 *
 * <p>分开的理由很实际：治理逻辑（配额、重试、落 ai_call_log、指标、token 归属、提示词指纹）
 * 与具体协议无关，之前它们和 RestClient 焊在一个类里，导致换 SDK 就得复制一遍治理代码。
 * 现在有两种传输实现：
 * <ul>
 *   <li>{@link NativeLlmTransport}：自研 OpenAI 兼容 HTTP 客户端（默认）；</li>
 *   <li>{@link SpringAiLlmTransport}：Spring AI Alibaba（DashScope）+ Spring AI OpenAI 兼容客户端。</li>
 * </ul>
 * 用 {@code zhida.llm.engine=native|spring-ai} 切换，运行期行为对上层完全一致。
 */
public interface LlmTransport {

    /** 传输实现名，写进日志便于排障。 */
    String name();

    /** 用给定配置发一次调用；失败必须抛 {@link LlmException}（可重试与否由它决定）。 */
    LlmResponse chat(LlmRequest request, ResolvedLlm config);

    /**
     * 流式调用。默认退化为一次性调用后整段回调——自研 HTTP 传输没有实现 SSE 解析，
     * 但接口层保持统一，上层不用关心底层能不能真流式。
     */
    default LlmResponse chatStream(LlmRequest request, ResolvedLlm config,
                                   java.util.function.Consumer<String> onDelta) {
        LlmResponse response = chat(request, config);
        if (onDelta != null && response.content() != null) {
            onDelta.accept(response.content());
        }
        return response;
    }

    /** 解析后的调用参数（来自 llm_config + 全局超时配置）。 */
    record ResolvedLlm(String provider, String baseUrl, String apiKey, String model,
                       double temperature, int timeoutSeconds) {

        /** 缓存键：密钥轮换/换模型/换地址都必须重建客户端。 */
        public String fingerprint() {
            return provider + "|" + baseUrl + "|" + model + "|" + temperature + "|"
                    + (apiKey == null ? 0 : apiKey.hashCode());
        }
    }
}
