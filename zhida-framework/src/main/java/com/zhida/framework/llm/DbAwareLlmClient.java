package com.zhida.framework.llm;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zhida.framework.llm.entity.AiCallLog;
import com.zhida.framework.llm.entity.LlmConfig;
import com.zhida.framework.llm.mapper.AiCallLogMapper;
import com.zhida.framework.llm.mapper.LlmConfigMapper;
import lombok.extern.slf4j.Slf4j;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 路由客户端：优先使用管理端 llm_config 中 enabled=1 的配置；
 * 无启用配置或配置为 mock 时走 Mock。配置变更即时生效（指纹缓存）。
 */
@Slf4j
public class DbAwareLlmClient implements LlmClient {

    private final LlmProperties properties;
    private final LlmConfigMapper configMapper;
    private final AiCallLogMapper callLogMapper;
    private final MockLlmClient mockClient = new MockLlmClient();
    private final Map<String, HttpLlmClient> httpClients = new ConcurrentHashMap<>();

    public DbAwareLlmClient(LlmProperties properties, LlmConfigMapper configMapper, AiCallLogMapper callLogMapper) {
        this.properties = properties;
        this.configMapper = configMapper;
        this.callLogMapper = callLogMapper;
    }

    @Override
    public LlmResponse chat(LlmRequest request) {
        long begin = System.currentTimeMillis();
        try {
            LlmResponse response;
            try {
                response = doChat(request);
            } catch (LlmException first) {
                // 可重试错误（网络/超时/响应结构异常）：退避 1.5s 后重试一次
                if (first.isRetryable()) {
                    log.warn("[LLM] 首次调用失败将重试 scene={} err={}", request.scene(), first.getMessage());
                    try {
                        Thread.sleep(1500);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                    }
                    response = doChat(request);
                } else {
                    throw first;
                }
            }
            record(request, response, (int) (System.currentTimeMillis() - begin), true);
            return response;
        } catch (Exception e) {
            record(request, null, (int) (System.currentTimeMillis() - begin), false);
            throw e;
        }
    }

    private LlmResponse doChat(LlmRequest request) {
        LlmConfig config = configMapper.selectOne(Wrappers.<LlmConfig>lambdaQuery()
                .eq(LlmConfig::getEnabled, 1)
                .last("LIMIT 1"));
        if (config == null || isMock(config)) {
            return mockClient.chat(request);
        }
        String fingerprint = config.getId() + "|" + Objects.hash(config.getBaseUrl(), config.getApiKey(),
                config.getModel(), config.getTemperature());
        HttpLlmClient client = httpClients.computeIfAbsent(fingerprint, k -> {
            LlmProperties p = new LlmProperties();
            p.setMock(false);
            p.setProvider(config.getProvider());
            p.setBaseUrl(config.getBaseUrl());
            p.setApiKey(config.getApiKey() == null ? "" : config.getApiKey());
            p.setModel(config.getModel());
            p.setTemperature(config.getTemperature() == null ? 0.7 : config.getTemperature().doubleValue());
            p.setTimeoutSeconds(properties.getTimeoutSeconds());
            log.info("[LLM] 启用管理端配置: {} / {} / {}", config.getProvider(), config.getBaseUrl(), config.getModel());
            return new HttpLlmClient(p);
        });
        return client.chat(request);
    }

    private boolean isMock(LlmConfig config) {
        return config.getMock() != null && config.getMock() == 1;
    }

    private void record(LlmRequest request, LlmResponse response, int costMs, boolean success) {
        try {
            AiCallLog logEntry = new AiCallLog();
            logEntry.setScene(request.scene());
            logEntry.setProvider(response == null ? "unknown" : response.provider());
            logEntry.setModel(response == null ? "unknown" : response.model());
            if (response != null) {
                logEntry.setTokensIn(response.tokensIn());
                logEntry.setTokensOut(response.tokensOut());
            }
            logEntry.setCostMs(costMs);
            logEntry.setSuccess(success ? 1 : 0);
            logEntry.setCreateTime(java.time.LocalDateTime.now());
            callLogMapper.insert(logEntry);
        } catch (Exception e) {
            log.warn("记录AI调用日志失败: {}", e.getMessage());
        }
    }
}
