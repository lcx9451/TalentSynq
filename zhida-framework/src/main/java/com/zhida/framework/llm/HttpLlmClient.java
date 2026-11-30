package com.zhida.framework.llm;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** OpenAI 兼容协议 HTTP 实现（DeepSeek/通义/智谱/Kimi/Ollama）。 */
@Slf4j
public class HttpLlmClient implements LlmClient {

    private final RestClient restClient;
    private final LlmProperties properties;
    private final ObjectMapper objectMapper = new ObjectMapper()
            .configure(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    public HttpLlmClient(LlmProperties properties) {
        this.properties = properties;
        JdkClientHttpRequestFactoryHolder f = new JdkClientHttpRequestFactoryHolder();
        this.restClient = RestClient.builder()
                .baseUrl(properties.getBaseUrl())
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + properties.getApiKey())
                .requestFactory(f.create(properties.getTimeoutSeconds()))
                .build();
    }

    @Override
    public LlmResponse chat(LlmRequest request) {
        Map<String, Object> body = new HashMap<>();
        body.put("model", properties.getModel());
        body.put("messages", request.messages());
        body.put("temperature", properties.getTemperature());
        body.put("stream", false);
        if (request.jsonMode()) {
            body.put("response_format", Map.of("type", "json_object"));
        }
        long begin = System.currentTimeMillis();
        String raw;
        try {
            raw = restClient.post()
                    .uri("/chat/completions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
        } catch (Exception e) {
            log.error("[LLM] 调用失败 scene={} provider={}", request.scene(), properties.getProvider(), e);
            throw new LlmException("大模型调用失败：" + e.getMessage(), e, true);
        }
        long cost = System.currentTimeMillis() - begin;
        try {
            ChatCompletionResponse resp = objectMapper.readValue(raw, ChatCompletionResponse.class);
            if (resp.choices() == null || resp.choices().isEmpty() || resp.choices().get(0).message() == null) {
                throw new LlmException("大模型返回内容为空");
            }
            String content = resp.choices().get(0).message().content();
            Integer in = resp.usage() == null ? null : resp.usage().prompt_tokens();
            Integer out = resp.usage() == null ? null : resp.usage().completion_tokens();
            log.info("[LLM] scene={} model={} cost={}ms tokens={}→{}", request.scene(), properties.getModel(), cost, in, out);
            return new LlmResponse(content, in, out, cost, properties.getProvider(), properties.getModel(), false);
        } catch (LlmException e) {
            throw e;
        } catch (Exception e) {
            // 响应结构异常时保留原始报文供排障，标记为可重试（上游可能返回了非JSON的限流/错误页）
            throw new LlmException("解析大模型响应失败：" + e.getMessage(), e, true);
        }
    }

    /** 延迟内部类避免类加载顺序问题。 */
    private static final class JdkClientHttpRequestFactoryHolder {
        org.springframework.http.client.JdkClientHttpRequestFactory create(int timeoutSeconds) {
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(15))
                    .build();
            org.springframework.http.client.JdkClientHttpRequestFactory factory =
                    new org.springframework.http.client.JdkClientHttpRequestFactory(client);
            factory.setReadTimeout(Duration.ofSeconds(timeoutSeconds));
            return factory;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ChatCompletionResponse(List<Choice> choices, Usage usage) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Choice(Message message) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Message(String role, String content) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Usage(Integer prompt_tokens, Integer completion_tokens) {
    }
}
