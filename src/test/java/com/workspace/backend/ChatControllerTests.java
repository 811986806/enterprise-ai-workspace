package com.workspace.backend;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ChatController.class, properties = "ticket-draft.timeout=1s")
@Import({ChatService.class, ChatControllerTests.ModelConfiguration.class})
class ChatControllerTests {
    private static final String TICKET = "订单 SO-1042，打印机断连，明早仓库要发货。";
    private static final String VALID = """
        {"summary":"打印机断连，影响明早发货。","missingInformation":[],
         "replyDraft":"您好，我们会核实后给您回复。"}
        """;

    @Autowired MockMvc mvc;
    @Autowired ModelStub model;

    @BeforeEach
    void resetModel() {
        model.calls.set(0);
        model.response = VALID;
        model.slow = false;
        model.prompt = null;
        model.failure = null;
        model.entered = null;
        model.release = null;
    }

    @Test
    void explicitEmptyArrayReturnsSuccess() throws Exception {
        submit(TICKET).andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.summary").value("打印机断连，影响明早发货。"))
            .andExpect(jsonPath("$.missingInformation").isArray())
            .andExpect(jsonPath("$.missingInformation").isEmpty())
            .andExpect(jsonPath("$.replyDraft").isString());
        assertEquals(1, model.calls.get());
    }

    @Test
    void missingArrayReturnsBadGatewayWithoutDraft() throws Exception {
        model.response = VALID.replace("\"missingInformation\":[],", "");
        assertInvalidModelOutput();
    }

    @Test
    void malformedOutputReturnsBadGatewayWithoutDraft() throws Exception {
        model.response = "{";
        assertInvalidModelOutput();
    }

    @Test
    void nonTextArrayItemReturnsBadGatewayWithoutDraft() throws Exception {
        model.response = VALID.replace("[]", "[123]");
        assertInvalidModelOutput();
    }

    @Test
    void nullArrayReturnsBadGatewayWithoutDraft() throws Exception {
        model.response = VALID.replace("[]", "null");
        assertInvalidModelOutput();
    }

    @Test
    void blankReplyReturnsBadGatewayWithoutDraft() throws Exception {
        model.response = VALID.replace("您好，我们会核实后给您回复。", "   ");
        assertInvalidModelOutput();
    }

    @Test
    void secondJsonDocumentReturnsBadGatewayWithoutDraft() throws Exception {
        model.response = VALID + "{}";
        assertInvalidModelOutput();
    }

    @Test
    void blankInputDoesNotCallModel() throws Exception {
        assertInvalidInput("  ");
    }

    @Test
    void overLimitInputDoesNotCallModel() throws Exception {
        assertInvalidInput("a".repeat(4_001));
    }

    @Test
    void exactlyAtLimitCallsModel() throws Exception {
        submit("a".repeat(4_000)).andExpect(status().isOk());
        assertEquals(1, model.calls.get());
    }

    @Test
    void timeoutReturnsGatewayTimeoutWithoutRetry() throws Exception {
        model.slow = true;
        submit(TICKET).andExpect(status().isGatewayTimeout())
            .andExpect(jsonPath("$.code").value("MODEL_TIMEOUT"))
            .andExpect(jsonPath("$.replyDraft").doesNotHaveJsonPath());
        assertEquals(1, model.calls.get());
    }

    @Test
    void sendsRulesAndRawTicketAsSeparateMessages() throws Exception {
        String message = TICKET + " 错误原文 {E-42}";
        submit(message).andExpect(status().isOk());
        assertEquals(1, model.calls.get());
        assertTrue(model.prompt.getInstructions().stream().anyMatch(m ->
            m.getMessageType().name().equals("SYSTEM") && m.getText().contains("不承诺换货")));
        assertTrue(model.prompt.getInstructions().stream().anyMatch(m ->
            m.getMessageType().name().equals("USER") && m.getText().contains(message)));
    }

    @Test
    void upstreamExceptionDetailsAreNotInResponse() throws Exception {
        model.failure = new IllegalStateException("synthetic upstream marker - must stay internal");
        submit(TICKET).andExpect(status().isBadGateway())
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(content()
                .json("{\"code\":\"MODEL_REQUEST_FAILED\"}",
                    JsonCompareMode.STRICT));
        assertEquals(1, model.calls.get());
    }

    private void assertInvalidModelOutput() throws Exception {
        submit(TICKET).andExpect(status().isBadGateway())
            .andExpect(jsonPath("$.code").value("MODEL_OUTPUT_INVALID"))
            .andExpect(jsonPath("$.replyDraft").doesNotHaveJsonPath());
        assertEquals(1, model.calls.get());
    }

    private void assertInvalidInput(String message) throws Exception {
        submit(message).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_CUSTOMER_MESSAGE"));
        assertEquals(0, model.calls.get());
    }

    private ResultActions submit(String message) throws Exception {
        var json = JsonMapper.builder().build();
        return mvc.perform(post("/api/ticket-drafts").contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(new ChatController.TicketDraftRequest(message))));
    }

    @TestConfiguration
    static class ModelConfiguration {
        @Bean ModelStub modelStub() { return new ModelStub(); }
    }

    static class ModelStub implements ChatModel {
        final AtomicInteger calls = new AtomicInteger();
        volatile String response;
        volatile boolean slow;
        volatile RuntimeException failure;
        volatile Prompt prompt;
        volatile CountDownLatch entered;
        volatile CountDownLatch release;

        @Override
        public ChatResponse call(Prompt prompt) {
            this.prompt = prompt;
            calls.incrementAndGet();
            if (failure != null) throw failure;
            var blocked = release;
            if (blocked != null) {
                entered.countDown();
                boolean waiting = true;
                while (waiting) {
                    try {
                        blocked.await();
                        waiting = false;
                    } catch (InterruptedException ignored) {
                        // 模拟收到取消信号后仍在处理的上游。
                    }
                }
            }
            if (slow) {
                try {
                    Thread.sleep(5_000);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted test model", ex);
                }
            }
            return new ChatResponse(List.of(new Generation(new AssistantMessage(response))));
        }
    }
}
