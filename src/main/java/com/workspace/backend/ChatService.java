package com.workspace.backend;

import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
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
    private final ThreadPoolExecutor executor;

    // 注入模型提供器，设置等待时限和并发上限。
    ChatService(ObjectProvider<ChatModel> chatModels, @Value("${ticket-draft.timeout:15s}") Duration deadline,
            @Value("${ticket-draft.max-concurrent-calls:4}") int maxConcurrentCalls) {
        this.chatModels = chatModels;
        this.deadline = deadline;
        // 用有界虚拟线程池执行调用，满额时立即拒绝。
        this.executor = new ThreadPoolExecutor(0, maxConcurrentCalls, 30, TimeUnit.SECONDS,
            new SynchronousQueue<>(), Thread.ofVirtual().factory());
    }

    enum Failure {
        INVALID_REQUEST, INVALID_CUSTOMER_MESSAGE, REQUEST_TOO_LARGE, UNSUPPORTED_REQUEST_MEDIA_TYPE,
        MODEL_NOT_CONFIGURED, MODEL_BUSY, MODEL_REQUEST_FAILED, MODEL_OUTPUT_INVALID, MODEL_TIMEOUT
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

        Future<String> call;
        try {
            // 用模型和原文提交一次生成任务。
            call = executor.submit(() -> new SpringAiDraftModel(ChatClient.create(model)).generate(message));
        } catch (RejectedExecutionException ex) {
            throw new DraftFailure(Failure.MODEL_BUSY);
        }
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
            // 解析后校验缺项上限，违规草稿沿用输出错误。
            var draft = TicketDraftParser.parse(output);
            TicketDraftValidator.validate(draft);
            return draft;
        } catch (IllegalArgumentException ex) {
            throw new DraftFailure(Failure.MODEL_OUTPUT_INVALID);
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }
}
