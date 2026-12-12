package com.workspace.backend;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ChatController.class, properties = {
    "ticket-draft.timeout=1s", "ticket-draft.max-concurrent-calls=1"
})
@Import({ChatService.class, ChatControllerTests.ModelConfiguration.class})
class TicketDraftConcurrencyTests {
    @Autowired MockMvc mvc;
    @Autowired ChatControllerTests.ModelStub model;

    @Test
    void timedOutCallKeepsItsSlotWhileTheModelIgnoresInterruption() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        model.entered = entered;
        model.release = release;
        try (var requests = Executors.newSingleThreadExecutor()) {
            var first = requests.submit(() -> submit().andExpect(status().isGatewayTimeout()));
            try {
                assertTrue(entered.await(5, TimeUnit.SECONDS));
                submit().andExpect(status().isServiceUnavailable())
                    .andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(content().json("{\"code\":\"MODEL_BUSY\"}", JsonCompareMode.STRICT));
                first.get(5, TimeUnit.SECONDS).andExpect(jsonPath("$.code").value("MODEL_TIMEOUT"));
                submit().andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("MODEL_BUSY"));
                assertEquals(1, model.calls.get());
            } finally {
                release.countDown();
            }
        }
    }

    private ResultActions submit() throws Exception {
        return mvc.perform(post("/api/ticket-drafts").contentType(MediaType.APPLICATION_JSON)
            .content("{\"customerMessage\":\"虚构工单，打印机断连。\"}"));
    }
}
