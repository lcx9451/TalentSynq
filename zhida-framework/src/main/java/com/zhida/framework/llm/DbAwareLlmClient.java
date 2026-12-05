package com.zhida.framework.llm;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zhida.framework.llm.entity.AiCallLog;
import com.zhida.framework.llm.entity.LlmConfig;
import com.zhida.framework.llm.mapper.AiCallLogMapper;
import com.zhida.framework.llm.mapper.LlmConfigMapper;
import lombok.extern.slf4j.Slf4j;

/**
 * 路由客户端：优先使用管理端 llm_config 中 enabled=1 的配置；
 * 无启用配置或配置为 mock 时走 Mock。配置变更即时生效（指纹缓存）。
 *
 * <p>只负责"选哪套配置 + 治理"（重试、日志、指标、token 记账）；
 * 真正发请求的动作交给 {@link LlmTransport}，因此 HTTP 直连与 Spring AI
 * 两种技术栈可以按配置切换，而治理逻辑只有一份。
 */
@Slf4j
public class DbAwareLlmClient implements LlmClient {

    private final LlmProperties properties;
    private final LlmConfigMapper configMapper;
    private final AiCallLogMapper callLogMapper;
    private final com.zhida.framework.metrics.BusinessMetrics metrics;
    private final TokenCostService tokenCost;
    private final LlmTransport transport;
    private final MockLlmClient mockClient = new MockLlmClient();

    public DbAwareLlmClient(LlmProperties properties, LlmConfigMapper configMapper, AiCallLogMapper callLogMapper,
                            com.zhida.framework.metrics.BusinessMetrics metrics, TokenCostService tokenCost,
                            LlmTransport transport) {
        this.properties = properties;
        this.configMapper = configMapper;
        this.callLogMapper = callLogMapper;
        this.metrics = metrics;
        this.tokenCost = tokenCost;
        this.transport = transport;
        log.info("[LLM] 传输实现: {}", transport.name());
    }

    @Override
    public LlmResponse chat(LlmRequest request) {
        return execute(request, null);
    }

    /**
     * 流式调用：治理逻辑与 {@link #chat} 共用一份。
     *
     * <p>唯一区别是重试：一旦已经往下游推过增量，就不能再重试——否则前端会看到
     * 前一段文本重复输出。所以只有"一个字都还没推出去"时才允许重试一次。
     */
    @Override
    public LlmResponse chatStream(LlmRequest request, java.util.function.Consumer<String> onDelta) {
        return execute(request, onDelta);
    }

    private LlmResponse execute(LlmRequest request, java.util.function.Consumer<String> onDelta) {
        long begin = System.currentTimeMillis();
        LlmConfig config = selectConfig();
        // 失败记录也要能看出"当时打算调谁"：排障时最没用的就是 provider=unknown
        boolean mock = config == null || isMock(config);
        String provider = mock ? "mock" : config.getProvider();
        String model = mock ? "mock" : config.getModel();
        java.util.concurrent.atomic.AtomicBoolean pushed = new java.util.concurrent.atomic.AtomicBoolean(false);
        java.util.function.Consumer<String> guarded = onDelta == null ? null : text -> {
            pushed.set(true);
            onDelta.accept(text);
        };
        try {
            LlmResponse response;
            try {
                response = doChat(request, config, guarded);
            } catch (LlmException first) {
                // 可重试错误（网络/超时/上游 5xx）：退避 1.5s 后重试一次；已推过增量则放弃
                if (first.isRetryable() && !pushed.get()) {
                    log.warn("[LLM] 首次调用失败将重试 scene={} err={}", request.scene(), first.getMessage());
                    try {
                        Thread.sleep(1500);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                    }
                    response = doChat(request, config, guarded);
                } else {
                    throw first;
                }
            }
            record(request, response, (int) (System.currentTimeMillis() - begin), true, provider, model);
            return response;
        } catch (Exception e) {
            record(request, null, (int) (System.currentTimeMillis() - begin), false, provider, model);
            throw e;
        }
    }

    private LlmConfig selectConfig() {
        return configMapper.selectOne(Wrappers.<LlmConfig>lambdaQuery()
                .eq(LlmConfig::getEnabled, 1)
                .last("LIMIT 1"));
    }

    private LlmResponse doChat(LlmRequest request, LlmConfig config,
                               java.util.function.Consumer<String> onDelta) {
        if (config == null || isMock(config)) {
            LlmResponse response = mockClient.chat(request);
            if (onDelta != null && response.content() != null) {
                onDelta.accept(response.content());
            }
            return response;
        }
        var resolved = new LlmTransport.ResolvedLlm(
                config.getProvider(),
                config.getBaseUrl(),
                config.getApiKey() == null ? "" : config.getApiKey(),
                config.getModel(),
                config.getTemperature() == null ? 0.7 : config.getTemperature().doubleValue(),
                properties.getTimeoutSeconds());
        return onDelta == null
                ? transport.chat(request, resolved)
                : transport.chatStream(request, resolved, onDelta);
    }

    private boolean isMock(LlmConfig config) {
        return config.getMock() != null && config.getMock() == 1;
    }

    /** 包级可见，供测试断言引擎开关选到了哪个实现。 */
    LlmTransport transport() {
        return transport;
    }

    private void record(LlmRequest request, LlmResponse response, int costMs, boolean success,
                        String attemptedProvider, String attemptedModel) {
        try {
            AiCallLog logEntry = new AiCallLog();
            logEntry.setScene(request.scene());
            logEntry.setBizId(request.bizId());
            logEntry.setRequestId(org.slf4j.MDC.get("requestId"));
            logEntry.setPromptVersion(PromptRegistry.version(request.scene()));
            logEntry.setPromptHash(PromptRegistry.fingerprint(request.messages()));
            logEntry.setProvider(response == null ? attemptedProvider : response.provider());
            logEntry.setModel(response == null ? attemptedModel : response.model());
            if (response != null) {
                logEntry.setTokensIn(response.tokensIn());
                logEntry.setTokensOut(response.tokensOut());
            }
            logEntry.setCostMs(costMs);
            logEntry.setSuccess(success ? 1 : 0);
            logEntry.setCreateTime(java.time.LocalDateTime.now());
            callLogMapper.insert(logEntry);
            // 指标在落库之后记：日志写失败不影响指标，指标异常也不影响主流程
            metrics.llmCall(request.scene(), logEntry.getProvider(), success, costMs);
            tokenCost.record(logEntry.getTokensIn(), logEntry.getTokensOut());
        } catch (Exception e) {
            log.warn("记录AI调用日志失败: {}", e.getMessage());
        }
    }
}
