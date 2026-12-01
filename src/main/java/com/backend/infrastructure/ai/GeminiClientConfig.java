package com.backend.infrastructure.ai;

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.Assert;

@Configuration(proxyBeanMethods = false)
public class GeminiClientConfig {

    @Bean
    public Client googleGenAiClient(
            @Value("${spring.ai.google.genai.api-key}") String apiKey,
            @Value("${app.chat.timeout-ms:30000}") int timeoutMs,
            @Value("${app.chat.base-url:https://generativelanguage.googleapis.com}") String baseUrl) {
        Assert.hasText(apiKey, "GEMINI_API_KEY must be configured");
        Assert.isTrue(timeoutMs > 0, "app.chat.timeout-ms must be positive");
        return Client.builder()
                .apiKey(apiKey)
                .vertexAI(false)
                .httpOptions(HttpOptions.builder()
                        .baseUrl(baseUrl)
                        .timeout(timeoutMs)
                        .retryOptions(HttpRetryOptions.builder().attempts(1).build())
                        .build())
                .build();
    }
}
