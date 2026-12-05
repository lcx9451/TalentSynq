package com.zhida.framework.llm;

import com.alibaba.cloud.ai.dashscope.api.DashScopeApi;
import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatModel;
import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatOptions;
import io.micrometer.observation.ObservationRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.ai.openai.api.ResponseFormat;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Spring AI 传输层。
 *
 * <p>两条路各用各的官方客户端，而不是把它们都塞进 OpenAI 兼容口：
 * <ul>
 *   <li>通义千问走 <b>Spring AI Alibaba</b> 的 {@link DashScopeChatModel}（阿里官方 SDK，原生协议）；</li>
 *   <li>DeepSeek/智谱/Kimi/Ollama 走 <b>Spring AI</b> 的 {@link OpenAiChatModel}（它们本就是 OpenAI 兼容协议）。</li>
 * </ul>
 *
 * <p>为什么仍然自己建模型实例、而不是用 starter 的自动装配：本项目的大模型参数存在
 * `llm_config` 表里、由管理端热切换（含加密的 Key），这是运行期数据，不是启动期配置。
 * 自动装配只认 application.yml，表达不了"一个库里多套配置、随时切"这件事。
 *
 * <p>客户端仍按 fingerprint 做 LRU 缓存，避免每次调用都重建 SDK 对象。
 */
@Slf4j
public class SpringAiLlmTransport implements LlmTransport {

    private static final int MAX_MODELS = 8;
    private static final ObservationRegistry NO_OBSERVATION = ObservationRegistry.NOOP;

    private final Map<String, ChatModel> models = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, ChatModel> eldest) {
            return size() > MAX_MODELS;
        }
    };

    @Override
    public String name() {
        return "spring-ai";
    }

    @Override
    public LlmResponse chat(LlmRequest request, ResolvedLlm config) {
        ChatModel model = chatModel(config);
        Prompt prompt = buildPrompt(request, config);
        long begin = System.currentTimeMillis();
        ChatResponse response;
        try {
            response = model.call(prompt);
        } catch (Exception e) {
            throw wrapFailure(request, config, e);
        }
        long cost = System.currentTimeMillis() - begin;
        if (response == null || response.getResult() == null || response.getResult().getOutput() == null) {
            throw new LlmException("大模型返回内容为空", null, true);
        }
        String content = response.getResult().getOutput().getText();
        if (content == null || content.isBlank()) {
            throw new LlmException("大模型返回内容为空", null, true);
        }
        Integer tokensIn = null;
        Integer tokensOut = null;
        if (response.getMetadata() != null && response.getMetadata().getUsage() != null) {
            tokensIn = response.getMetadata().getUsage().getPromptTokens();
            tokensOut = response.getMetadata().getUsage().getCompletionTokens();
        }
        log.info("[LLM][spring-ai] scene={} model={} cost={}ms tokens={}→{}",
                request.scene(), config.model(), cost, tokensIn, tokensOut);
        return new LlmResponse(content, tokensIn, tokensOut, cost, config.provider(), config.model(), false);
    }

    /**
     * 真流式：SDK 每产出一个 chunk 就回调，同时累积完整文本。
     *
     * <p>用 {@code toIterable()} 在调用线程（Tomcat 虚拟线程）里阻塞消费，
     * 比 subscribe + CountDownLatch 简单，也不会丢背压。
     */
    @Override
    public LlmResponse chatStream(LlmRequest request, ResolvedLlm config, Consumer<String> onDelta) {
        ChatModel model = chatModel(config);
        Prompt prompt = buildPrompt(request, config);
        StringBuilder buffer = new StringBuilder();
        Integer[] tokens = new Integer[2];
        int chunks = 0;
        long begin = System.currentTimeMillis();
        try {
            for (ChatResponse chunk : model.stream(prompt).toIterable()) {
                if (chunk == null) {
                    continue;
                }
                String text = chunk.getResult() == null || chunk.getResult().getOutput() == null
                        ? null : chunk.getResult().getOutput().getText();
                if (text != null && !text.isEmpty()) {
                    buffer.append(text);
                    chunks++;
                    if (onDelta != null) {
                        onDelta.accept(text);
                    }
                }
                if (chunk.getMetadata() != null && chunk.getMetadata().getUsage() != null) {
                    Integer in = chunk.getMetadata().getUsage().getPromptTokens();
                    Integer out = chunk.getMetadata().getUsage().getCompletionTokens();
                    if (in != null) {
                        tokens[0] = in;
                    }
                    if (out != null) {
                        tokens[1] = out;
                    }
                }
            }
        } catch (Exception e) {
            throw wrapFailure(request, config, e);
        }
        long cost = System.currentTimeMillis() - begin;
        String content = buffer.toString();
        if (content.isBlank()) {
            throw new LlmException("大模型返回内容为空", null, true);
        }
        log.info("[LLM][spring-ai][stream] scene={} model={} cost={}ms tokens={}→{} chunks={}",
                request.scene(), config.model(), cost, tokens[0], tokens[1], chunks);
        return new LlmResponse(content, tokens[0], tokens[1], cost, config.provider(), config.model(), false);
    }

    /** 组装 Prompt：schema 按厂商能力分级下发，非 OpenAI 官方注入提示。 */
    private Prompt buildPrompt(LlmRequest request, ResolvedLlm config) {
        boolean openAiCompatible = !useNativeDashScope(config);
        boolean schemaSupported = openAiCompatible
                && LlmResponseFormat.schemaSupported(config.provider(), config.baseUrl());
        // 不支持服务端 schema 的厂商（包括 DashScope 原生协议）：schema 进 system 提示
        List<ChatMessage> messages = (request.jsonSchema() != null && !schemaSupported)
                ? LlmResponseFormat.withSchemaHint(request.messages(), request.jsonSchema())
                : request.messages();
        if (request.jsonSchema() != null) {
            log.info("[LLM][spring-ai] 结构化输出 scene={} 方式={} schema={}B", request.scene(),
                    schemaSupported ? "response_format=json_schema" : "response_format=json_object + 提示注入",
                    request.jsonSchema().length());
        }
        return openAiCompatible
                ? new Prompt(toMessages(messages), openAiOptions(request, config, schemaSupported))
                : new Prompt(toMessages(messages));
    }

    /** Spring AI 已按状态码分好类：4xx 不可重试，其余（网络/超时/5xx）可重试。 */
    private LlmException wrapFailure(LlmRequest request, ResolvedLlm config, Exception e) {
        boolean retryable = !nonTransient(e);
        log.error("[LLM][spring-ai] 调用失败 scene={} provider={} retryable={}", request.scene(),
                config.provider(), retryable, e);
        return new LlmException("大模型调用失败：" + abbreviate(e.getMessage()), e, retryable);
    }

    /**
     * 请求级 options：model / temperature 之外，按厂商能力设置结构化输出。
     * 必须放请求级而不是客户端级，因为同一个客户端会被不同场景复用，
     * 有的场景要 schema、有的只是普通对话。
     */
    private OpenAiChatOptions openAiOptions(LlmRequest request, ResolvedLlm config, boolean schemaSupported) {
        OpenAiChatOptions.Builder builder = OpenAiChatOptions.builder()
                .model(config.model())
                .temperature(config.temperature())
                // 流式默认不回 usage，开了之后最后一个 chunk 才带 token 数，否则记账为 0
                .streamUsage(true);
        if (!request.jsonMode()) {
            return builder.build();
        }
        if (request.jsonSchema() != null && schemaSupported) {
            Map<String, Object> schema = LlmResponseFormat.parse(request.jsonSchema());
            if (schema != null) {
                builder.responseFormat(ResponseFormat.builder()
                        .type(ResponseFormat.Type.JSON_SCHEMA)
                        .jsonSchema(ResponseFormat.JsonSchema.builder()
                                .name(request.scene().toLowerCase())
                                .schema(schema)
                                // 反射生成的 schema 不满足 strict 的 required/additionalProperties 要求
                                .strict(false)
                                .build())
                        .build());
                return builder.build();
            }
        }
        builder.responseFormat(ResponseFormat.builder().type(ResponseFormat.Type.JSON_OBJECT).build());
        return builder.build();
    }

    private List<Message> toMessages(List<ChatMessage> messages) {
        List<Message> result = new ArrayList<>(messages.size());
        for (ChatMessage m : messages) {
            String role = m.role() == null ? "user" : m.role().toLowerCase();
            result.add(switch (role) {
                case "system" -> new SystemMessage(m.content());
                case "assistant" -> new AssistantMessage(m.content());
                default -> new UserMessage(m.content());
            });
        }
        return result;
    }

    private ChatModel chatModel(ResolvedLlm config) {
        String key = config.fingerprint();
        synchronized (models) {
            ChatModel cached = models.get(key);
            if (cached != null) {
                return cached;
            }
            ChatModel created = useNativeDashScope(config)
                    ? dashScopeModel(config)
                    : openAiCompatibleModel(config);
            models.put(key, created);
            log.info("[LLM][spring-ai] 构建客户端: provider={} model={} baseUrl={} 协议={}",
                    config.provider(), config.model(), config.baseUrl(),
                    useNativeDashScope(config) ? "dashscope-native" : "openai-compatible");
            return created;
        }
    }

    /**
     * 是否走 DashScope 原生协议。
     *
     * <p>管理端把通义千问配成了 {@code .../compatible-mode/v1}，那是 OpenAI 兼容口，
     * 与原生协议的路径完全不同；照着 provider=dashscope 就选原生客户端会 404。
     * 所以用 baseUrl 判断意图：带 compatible-mode 的按 OpenAI 兼容处理，其余才走原生。
     */
    private boolean useNativeDashScope(ResolvedLlm config) {
        return nativeDashScope(config.provider(), config.baseUrl());
    }

    /** 包级可见纯函数：provider + baseUrl → 走原生协议还是 OpenAI 兼容口。 */
    static boolean nativeDashScope(String provider, String baseUrl) {
        if (!"dashscope".equalsIgnoreCase(provider)) {
            return false;
        }
        String url = baseUrl == null ? "" : baseUrl.toLowerCase();
        return !url.contains("compatible-mode");
    }

    /** 通义千问：Spring AI Alibaba 原生 DashScope 协议。 */
    private ChatModel dashScopeModel(ResolvedLlm config) {
        DashScopeApi api = DashScopeApi.builder()
                .apiKey(config.apiKey())
                .baseUrl(config.baseUrl())
                .restClientBuilder(restClientBuilder(config.timeoutSeconds()))
                .build();
        DashScopeChatOptions options = new DashScopeChatOptions();
        options.setModel(config.model());
        options.setTemperature(config.temperature());
        return DashScopeChatModel.builder()
                .dashScopeApi(api)
                .defaultOptions(options)
                .toolCallingManager(ToolCallingManager.builder().build())
                .retryTemplate(noInternalRetry())
                .observationRegistry(NO_OBSERVATION)
                .build();
    }

    /** DeepSeek/智谱/Kimi/Ollama：OpenAI 兼容协议，用 Spring AI 的 OpenAI 客户端。 */
    private ChatModel openAiCompatibleModel(ResolvedLlm config) {
        OpenAiApi api = OpenAiApi.builder()
                .baseUrl(config.baseUrl())
                .apiKey(config.apiKey())
                // 与自研实现保持同一请求路径：baseUrl 原样保留，不再叠加 /v1，
                // 否则 baseUrl 已含版本段（如智谱 /api/paas/v4）会被拼成 /v1/v1/...
                .completionsPath("/chat/completions")
                .restClientBuilder(restClientBuilder(config.timeoutSeconds()))
                .build();
        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .model(config.model())
                .temperature(config.temperature())
                .build();
        return new OpenAiChatModel(api, options, ToolCallingManager.builder().build(),
                noInternalRetry(), NO_OBSERVATION);
    }

    /**
     * RestClient 超时：沿用 zhida.llm.timeout-seconds。
     * 不设的话 Reactor/RestClient 默认可以一直挂着，比不切换技术栈更糟。
     */
    private RestClient.Builder restClientBuilder(int timeoutSeconds) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofSeconds(timeoutSeconds <= 0 ? 120 : timeoutSeconds));
        return RestClient.builder().requestFactory(factory);
    }

    /**
     * 关掉 SDK 内部重试：外层 {@link DbAwareLlmClient} 已有"失败退避 1.5s 重试一次"的治理，
     * 两边都重试会变成 3×2 次，超时场景下把一次请求拖到数分钟。
     */
    private RetryTemplate noInternalRetry() {
        return RetryTemplate.builder().maxAttempts(1).build();
    }

    /** Spring AI 可能把原始异常包在重试/包装异常里，沿 cause 链判断类型。 */
    private static boolean nonTransient(Throwable error) {
        for (Throwable t = error; t != null && t != t.getCause(); t = t.getCause()) {
            if (t instanceof NonTransientAiException) {
                return true;
            }
        }
        return false;
    }

    /** 错误报文可能很长（含上游整段 JSON），提示与日志只保留前 500 字符。 */
    private static String abbreviate(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= 500 ? text : text.substring(0, 500) + "...";
    }
}
