package com.zhida.framework.llm;

import lombok.extern.slf4j.Slf4j;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 自研 OpenAI 兼容 HTTP 传输（DeepSeek/通义/智谱/Kimi/Ollama 都走这条）。
 *
 * <p>客户端按 fingerprint 做 LRU 缓存：密钥轮换、换模型、换地址都会生成新 key，
 * 上限 8 个防止长期运行内存增长。
 */
@Slf4j
public class NativeLlmTransport implements LlmTransport {

    private static final int MAX_CLIENTS = 8;

    private final Map<String, HttpLlmClient> clients = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, HttpLlmClient> eldest) {
            return size() > MAX_CLIENTS;
        }
    };

    @Override
    public String name() {
        return "native-http";
    }

    @Override
    public LlmResponse chat(LlmRequest request, ResolvedLlm config) {
        return client(config).chat(request);
    }

    private HttpLlmClient client(ResolvedLlm config) {
        String key = config.fingerprint();
        synchronized (clients) {
            HttpLlmClient cached = clients.get(key);
            if (cached != null) {
                return cached;
            }
            LlmProperties p = new LlmProperties();
            p.setMock(false);
            p.setProvider(config.provider());
            p.setBaseUrl(config.baseUrl());
            p.setApiKey(config.apiKey() == null ? "" : config.apiKey());
            p.setModel(config.model());
            p.setTemperature(config.temperature());
            p.setTimeoutSeconds(config.timeoutSeconds());
            HttpLlmClient created = new HttpLlmClient(p);
            clients.put(key, created);
            return created;
        }
    }
}
