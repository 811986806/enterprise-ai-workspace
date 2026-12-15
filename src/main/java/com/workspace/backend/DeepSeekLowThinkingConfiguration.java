package com.workspace.backend;

import java.io.IOException;
import java.net.URI;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.restclient.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpMethod;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

@Configuration(proxyBeanMethods = false)
@Profile("deepseek")
class DeepSeekLowThinkingConfiguration {

    // Spring AI 2.0.3 仅支持 HIGH/MAX，待原生支持 LOW 后移除此适配。
    @Bean
    RestClientCustomizer deepSeekLowThinking(
            @Value("${spring.ai.deepseek.chat.base-url:${spring.ai.deepseek.base-url:https://api.deepseek.com}}") String baseUrl,
            @Value("${spring.ai.deepseek.chat.completions-path:/chat/completions}") String path) {
        // 只处理指定聊天端点的同步请求，不更改其他客户端的请求内容。
        var endpoint = URI.create(baseUrl.replaceFirst("/+$", "") + path);
        var json = new JsonMapper();
        return builder -> builder.requestInterceptor((request, body, execution) -> {
            if (request.getMethod() != HttpMethod.POST || !endpoint.equals(request.getURI())) {
                return execution.execute(request, body);
            }
            var payload = json.readTree(body);
            if (!(payload instanceof ObjectNode chat) || !"deepseek-flash".equals(chat.path("model").asString())
                    || chat.path("stream").asBoolean(false)
                    || !"enabled".equals(chat.at("/thinking/type").asString())) {
                return execution.execute(request, body);
            }
            if (chat.has("reasoning_effort") && !"low".equals(chat.path("reasoning_effort").asString())) {
                throw new IOException("Conflicting DeepSeek reasoning effort");
            }
            // 仅补齐推理强度，同步更新序列化后的请求长度。
            chat.put("reasoning_effort", "low");
            byte[] encoded = json.writeValueAsBytes(chat);
            request.getHeaders().setContentLength(encoded.length);
            return execution.execute(request, encoded);
        });
    }
}
