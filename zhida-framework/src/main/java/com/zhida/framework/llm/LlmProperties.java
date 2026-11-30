package com.zhida.framework.llm;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "zhida.llm")
public class LlmProperties {

    /** true = Mock 模式（无 API Key 也可全流程演示） */
    private boolean mock = true;

    /** deepseek / dashscope / zhipu / moonshot / ollama */
    private String provider = "deepseek";

    private String baseUrl = "https://api.deepseek.com";

    private String apiKey = "";

    private String model = "deepseek-chat";

    private double temperature = 0.7;

    private int timeoutSeconds = 120;
}
