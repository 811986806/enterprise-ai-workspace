package com.workspace.backend;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

@SpringBootTest(properties = {"spring.ai.deepseek.api-key=test-only", "spring.ai.deepseek.base-url=http://127.0.0.1:1", "DEEPSEEK_MODEL=deepseek-flash"})
@ActiveProfiles("deepseek")
@Import(DeepSeekProfileTests.Fixture.class)
class DeepSeekProfileTests {
    @Autowired ChatService service;
    @Autowired MockRestServiceServer upstream;

    @Test
    void deepSeekRequestUsesJsonModeAndDoesNotRetryServerFailure() {
        upstream.expect(ExpectedCount.once(), requestTo("http://127.0.0.1:1/chat/completions"))
            .andExpect(method(HttpMethod.POST))
            .andExpect(jsonPath("$.model").value("deepseek-flash"))
            .andExpect(jsonPath("$.response_format.type").value("json_object"))
            .andExpect(jsonPath("$.thinking.type").value("disabled"))
            .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        var error = assertThrows(ChatService.DraftFailure.class,
            () -> service.createDraft("模拟工单 SO-1042，打印机断连。"));
        assertEquals(ChatService.Failure.MODEL_REQUEST_FAILED, error.failure());
        upstream.verify();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Fixture {
        private final RestClient.Builder builder = RestClient.builder();

        @Bean @Primary
        RestClient.Builder deepSeekTestClient(MockRestServiceServer upstream) {
            return builder;
        }

        @Bean
        MockRestServiceServer upstream() {
            return MockRestServiceServer.bindTo(builder).build();
        }
    }
}