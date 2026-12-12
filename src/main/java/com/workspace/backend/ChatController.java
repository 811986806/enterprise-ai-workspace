package com.workspace.backend;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * 本控制类处理售后工单草稿请求。客服提交工单原文后，控制器将原文交给工单服务处理，并返回问题摘要、待补信息和回复草稿。
 * 接口先限制请求体大小再解析 JSON。输入无效、模型不可用、结果异常或等待超时均使用对应状态码和固定错误码，便于页面给出明确提示。响应禁止缓存，也不会返回供应商的异常细节。
 * 这里不查订单、不核验客户身份，也不会发送回复或发起换货，草稿由客服审核。
 */
@RestController
class ChatController {
    // 限制原始请求字节，解析时拒绝尾随 JSON。
    private static final int MAX_BODY_BYTES = 64 * 1024;
    private static final JsonMapper JSON = JsonMapper.builder()
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .build();

    private final ChatService chatService;

    // 注入工单服务供接口调用。
    ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    // 请求参数只包含客服提交的工单原文。
    record TicketDraftRequest(String customerMessage) {}
    record DraftError(String code) {}

    // 从请求体读取工单原文并返回草稿。
    @PostMapping("/api/ticket-drafts")
    ResponseEntity<TicketDraft> createDraft(HttpServletRequest request) {
        var ticket = readTicket(request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(chatService.createDraft(ticket.customerMessage()));
    }

    private TicketDraftRequest readTicket(HttpServletRequest request) {
        if (request.getContentLengthLong() > MAX_BODY_BYTES) {
            throw new ChatService.DraftFailure(ChatService.Failure.REQUEST_TOO_LARGE);
        }
        if (request.getContentType() == null) {
            throw new ChatService.DraftFailure(ChatService.Failure.UNSUPPORTED_REQUEST_MEDIA_TYPE);
        }
        try {
            var contentType = MediaType.parseMediaType(request.getContentType());
            if (!MediaType.APPLICATION_JSON.includes(contentType)
                    && !("application".equals(contentType.getType()) && contentType.getSubtype().endsWith("+json"))) {
                throw new ChatService.DraftFailure(ChatService.Failure.UNSUPPORTED_REQUEST_MEDIA_TYPE);
            }
        } catch (InvalidMediaTypeException ex) {
            throw new ChatService.DraftFailure(ChatService.Failure.UNSUPPORTED_REQUEST_MEDIA_TYPE);
        }

        try {
            // 多读一个字节以识别无长度头的超限请求。
            var body = request.getInputStream().readNBytes(MAX_BODY_BYTES + 1);
            if (body.length > MAX_BODY_BYTES) {
                throw new ChatService.DraftFailure(ChatService.Failure.REQUEST_TOO_LARGE);
            }
            var json = JSON.readTree(body);
            if (json == null || !json.isObject()) {
                throw new ChatService.DraftFailure(ChatService.Failure.INVALID_REQUEST);
            }
            var message = json.get("customerMessage");
            if (message != null && !message.isNull() && !message.isString()) {
                throw new ChatService.DraftFailure(ChatService.Failure.INVALID_REQUEST);
            }
            return new TicketDraftRequest(message == null || message.isNull() ? null : message.asString());
        } catch (IOException | JacksonException ex) {
            throw new ChatService.DraftFailure(ChatService.Failure.INVALID_REQUEST);
        }
    }

    @ExceptionHandler(ChatService.DraftFailure.class)
    ResponseEntity<DraftError> handleFailure(ChatService.DraftFailure error) {
        // 按服务失败类型初始化 HTTP 状态。
        var status = switch (error.failure()) {
            case INVALID_REQUEST, INVALID_CUSTOMER_MESSAGE -> HttpStatus.BAD_REQUEST;
            case REQUEST_TOO_LARGE -> HttpStatus.CONTENT_TOO_LARGE;
            case UNSUPPORTED_REQUEST_MEDIA_TYPE -> HttpStatus.UNSUPPORTED_MEDIA_TYPE;
            case MODEL_NOT_CONFIGURED, MODEL_BUSY -> HttpStatus.SERVICE_UNAVAILABLE;
            case MODEL_REQUEST_FAILED, MODEL_OUTPUT_INVALID -> HttpStatus.BAD_GATEWAY;
            case MODEL_TIMEOUT -> HttpStatus.GATEWAY_TIMEOUT;
        };
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
            .body(new DraftError(error.failure().name()));
    }
}
