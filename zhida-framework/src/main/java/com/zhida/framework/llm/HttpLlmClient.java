package com.zhida.framework.llm;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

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
        boolean schemaSupported = LlmResponseFormat.schemaSupported(properties.getProvider(), properties.getBaseUrl());
        // 不支持服务端 schema 的厂商，把 schema 拼进 system 提示；支持的原样交给 response_format
        List<ChatMessage> messages = (request.jsonSchema() != null && !schemaSupported)
                ? LlmResponseFormat.withSchemaHint(request.messages(), request.jsonSchema())
                : request.messages();
        Map<String, Object> body = new HashMap<>();
        body.put("model", properties.getModel());
        body.put("messages", messages);
        body.put("temperature", properties.getTemperature());
        body.put("stream", false);
        Map<String, Object> responseFormat =
                LlmResponseFormat.body(request.jsonMode(), request.jsonSchema(), schemaSupported);
        if (responseFormat != null) {
            body.put("response_format", responseFormat);
        }
        if (request.jsonSchema() != null) {
            log.info("[LLM] 结构化输出 scene={} 方式={} schema={}B", request.scene(),
                    schemaSupported ? "response_format=json_schema" : "response_format=json_object + 提示注入",
                    request.jsonSchema().length());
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
        } catch (RestClientResponseException e) {
            log.error("[LLM] 调用失败 scene={} provider={} status={}", request.scene(), properties.getProvider(),
                    e.getStatusCode().value());
            // 4xx 是"这次请求本身就错了"（Key 无效、额度耗尽、参数不合规），重试只会再错一次；
            // 只对 408/429/5xx 重试
            int status = e.getStatusCode().value();
            boolean retryable = status == 408 || status == 429 || status >= 500;
            throw new LlmException("大模型调用失败：" + status + " " + abbreviate(e.getResponseBodyAsString()), e, retryable);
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

    /** 错误报文可能很长，日志与前端提示只保留前 500 字符。 */
    private static String abbreviate(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= 500 ? text : text.substring(0, 500) + "...";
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
