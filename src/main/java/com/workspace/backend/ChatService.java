package com.workspace.backend;

import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
class ChatService {
    private final ObjectProvider<ChatModel> chatModels;
    private final Duration deadline;
    // 创建虚拟线程执行器，独立等待模型结果。
    private final java.util.concurrent.ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    // 注入模型提供器并设置等待时限。
    ChatService(ObjectProvider<ChatModel> chatModels, @Value("${ticket-draft.timeout:15s}") Duration deadline) {
        this.chatModels = chatModels;
        this.deadline = deadline;
    }

    enum Failure {
        INVALID_CUSTOMER_MESSAGE, MODEL_NOT_CONFIGURED, MODEL_REQUEST_FAILED, MODEL_OUTPUT_INVALID, MODEL_TIMEOUT
    }

    static final class DraftFailure extends RuntimeException {
        private final Failure failure;

        // 用失败类型生成固定错误码。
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

        // 用所选模型和原文创建一次生成任务。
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
            return TicketDraftParser.parse(output);
        } catch (IllegalArgumentException ex) {
            throw new DraftFailure(Failure.MODEL_OUTPUT_INVALID);
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }
}
