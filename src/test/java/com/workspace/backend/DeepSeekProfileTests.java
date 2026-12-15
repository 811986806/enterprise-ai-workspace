package com.workspace.backend;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.restclient.RestClientCustomizer;
import org.springframework.http.MediaType;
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
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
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

    @BeforeEach
    void resetExpectations() {
        upstream.reset();
    }

    @Test
    void deepSeekRequestUsesJsonModeAndDoesNotRetryServerFailure() {
        upstream.expect(ExpectedCount.once(), requestTo("http://127.0.0.1:1/chat/completions"))
            .andExpect(method(HttpMethod.POST))
            .andExpect(jsonPath("$.model").value("deepseek-flash"))
            .andExpect(jsonPath("$.response_format.type").value("json_object"))
            .andExpect(jsonPath("$.thinking.type").value("enabled"))
            .andExpect(jsonPath("$.reasoning_effort").value("low"))
            .andExpect(jsonPath("$.max_tokens").value(2048))
            .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        var error = assertThrows(ChatService.DraftFailure.class,
            () -> service.createDraft("模拟工单 SO-1042，打印机断连。"));
        assertEquals(ChatService.Failure.MODEL_REQUEST_FAILED, error.failure());
        upstream.verify();
    }

    @Test
    void parsesOnlyFinalContentWhenThinkingIsEnabled() {
        String response = """
            {"id":"fixture","object":"chat.completion","created":1,"model":"deepseek-flash",
             "choices":[{"index":0,"finish_reason":"stop","message":{"role":"assistant",
               "reasoning_content":"internal-test-marker",
               "content":"{\\"summary\\":\\"摘要\\",\\"missingInformation\\":[],\\"replyDraft\\":\\"回复\\"}"}}]}
            """;
        upstream.expect(ExpectedCount.once(), requestTo("http://127.0.0.1:1/chat/completions"))
            .andExpect(jsonPath("$.reasoning_effort").value("low"))
            .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));

        assertEquals(new TicketDraft("摘要", java.util.List.of(), "回复"), service.createDraft("订单 SO-401。"));
        upstream.verify();
    }

    @Test
    void leavesOtherRequestsUntouched(@Autowired RestClient.Builder builder) {
        String target = "http://127.0.0.1:1/chat/completions";
        var client = builder.clone().build();
        var samples = java.util.List.of(
            new String[] {target + "/other", "deepseek-flash", "enabled"},
            new String[] {target, "other", "enabled"},
            new String[] {target, "deepseek-flash", "disabled"});
        for (var sample : samples) {
            upstream.expect(requestTo(sample[0]))
                .andExpect(jsonPath("$.reasoning_effort").doesNotExist())
                .andRespond(withSuccess());
        }
        for (var sample : samples) {
            client.post().uri(sample[0]).contentType(MediaType.APPLICATION_JSON)
                .body(requestBody(sample[1], sample[2])).retrieve().toBodilessEntity();
        }
        upstream.verify();
    }

    @Test
    void rejectsConflictingEffortBeforeSending(@Autowired RestClient.Builder builder) {
        var client = builder.clone().build();
        assertThrows(org.springframework.web.client.ResourceAccessException.class, () ->
            client.post().uri("http://127.0.0.1:1/chat/completions").contentType(MediaType.APPLICATION_JSON)
                .body("""
                    {"model":"deepseek-flash","thinking":{"type":"enabled"},"reasoning_effort":"high"}
                    """).retrieve().toBodilessEntity());
        upstream.verify();
    }

    private String requestBody(String model, String type) {
        return """
            {"model":"%s","thinking":{"type":"%s"}}
            """.formatted(model, type);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Fixture {
        private final RestClient.Builder builder = RestClient.builder();

        @Bean @Primary
        RestClient.Builder deepSeekTestClient(MockRestServiceServer upstream) {
            return builder;
        }

        @Bean
        MockRestServiceServer upstream(@Qualifier("deepSeekLowThinking") RestClientCustomizer customizer) {
            customizer.customize(builder);
            return MockRestServiceServer.bindTo(builder).build();
        }
    }
}