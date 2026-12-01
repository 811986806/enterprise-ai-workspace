package com.workspace.backend;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ChatController.class)
@Import(ChatService.class)
class TicketDraftWithoutModelTests {
    @Autowired MockMvc mvc;

    @Test
    void validInputWithoutConfiguredModelReturnsServiceUnavailable() throws Exception {
        mvc.perform(post("/api/ticket-drafts")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"customerMessage\":\"Printer disconnects.\"}"))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.code").value("MODEL_NOT_CONFIGURED"))
            .andExpect(jsonPath("$.replyDraft").doesNotHaveJsonPath());
    }
}