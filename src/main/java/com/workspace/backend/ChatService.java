package com.workspace.backend;

import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
class ChatService {
    private static final JsonMapper JSON = JsonMapper.builder()
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .build();

    private final ObjectProvider<ChatModel> chatModels;
    private final Duration deadline;
    private final java.util.concurrent.ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    ChatService(ObjectProvider<ChatModel> chatModels, @Value("${ticket-draft.timeout:15s}") Duration deadline) {
        this.chatModels = chatModels;
        this.deadline = deadline;
    }

    record TicketDraft(String summary, List<String> missingInformation, String replyDraft) {}

    enum Failure {
        INVALID_CUSTOMER_MESSAGE, MODEL_NOT_CONFIGURED, MODEL_REQUEST_FAILED, MODEL_OUTPUT_INVALID, MODEL_TIMEOUT
    }

    static final class DraftFailure extends RuntimeException {
        private final Failure failure;

        DraftFailure(Failure failure) {
            super(failure.name());
            this.failure = failure;
        }

        Failure failure() { return failure; }
    }

    // 校验传入原文，调用模型并解析草稿。
    TicketDraft createDraft(String message) {
        if (message == null || message.isBlank() || message.codePointCount(0, message.length()) > 4_000) {
            throw new DraftFailure(Failure.INVALID_CUSTOMER_MESSAGE);
        }
        var model = chatModels.getIfUnique();
        if (model == null) {
            throw new DraftFailure(Failure.MODEL_NOT_CONFIGURED);
        }

        var call = executor.submit(() -> new SpringAiDraftModel(ChatClient.create(model)).generate(message));
        String output;
        try {
            output = call.get(deadline.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException ex) {
            call.cancel(true);
            throw new DraftFailure(Failure.MODEL_TIMEOUT);
        } catch (ExecutionException ex) {
            throw new DraftFailure(Failure.MODEL_REQUEST_FAILED);
        } catch (InterruptedException ex) {
            call.cancel(true);
            Thread.currentThread().interrupt();
            throw new DraftFailure(Failure.MODEL_REQUEST_FAILED);
        }
        try {
            return parseDraft(output);
        } catch (IllegalArgumentException ex) {
            throw new DraftFailure(Failure.MODEL_OUTPUT_INVALID);
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }

    private static TicketDraft parseDraft(String output) {
        if (output == null || output.isBlank()) {
            throw new IllegalArgumentException("Empty model output");
        }
        JsonNode root;
        try {
            root = JSON.readTree(output);
        } catch (tools.jackson.core.JacksonException ex) {
            throw new IllegalArgumentException("Invalid JSON", ex);
        }
        if (root == null || !root.isObject()) {
            throw new IllegalArgumentException("Expected an object");
        }
        JsonNode missing = root.get("missingInformation");
        if (missing == null || !missing.isArray()) {
            throw new IllegalArgumentException("Expected missingInformation array");
        }
        List<String> items = new ArrayList<>();
        for (JsonNode item : missing) {
            items.add(nonBlankText(item));
        }
        return new TicketDraft(nonBlankText(root.get("summary")), List.copyOf(items),
            nonBlankText(root.get("replyDraft")));
    }

    private static String nonBlankText(JsonNode value) {
        if (value == null || !value.isString() || value.asString().isBlank()) {
            throw new IllegalArgumentException("Expected non-blank text");
        }
        return value.asString();
    }

}