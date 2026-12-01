package com.workspace.backend;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 本控制类处理售后工单草稿请求。客服提交工单原文后，控制器将原文交给工单服务处理，并返回问题摘要、待补信息和回复草稿。输入无效、模型不可用、结果异常或等待超时均使用对应状态码和固定错误码，便于页面给出明确提示。响应禁止缓存，也不会返回供应商的异常细节。这里不查订单、不核验客户身份，也不会发送回复或发起换货，草稿由客服审核。
 */
@RestController
class ChatController {
    private final ChatService chatService;

    // 注入工单服务供接口调用。
    ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    // 请求参数只包含客服提交的工单原文。
    record TicketDraftRequest(String customerMessage) {}
    record DraftError(String code) {}

    // 接收工单原文，调用服务并返回草稿。
    @PostMapping("/api/ticket-drafts")
    ResponseEntity<TicketDraft> createDraft(@RequestBody TicketDraftRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(chatService.createDraft(request.customerMessage()));
    }

    @ExceptionHandler(ChatService.DraftFailure.class)
    ResponseEntity<DraftError> handleFailure(ChatService.DraftFailure error) {
        // 按服务失败类型初始化 HTTP 状态。
        var status = switch (error.failure()) {
            case INVALID_CUSTOMER_MESSAGE -> HttpStatus.BAD_REQUEST;
            case MODEL_NOT_CONFIGURED -> HttpStatus.SERVICE_UNAVAILABLE;
            case MODEL_REQUEST_FAILED, MODEL_OUTPUT_INVALID -> HttpStatus.BAD_GATEWAY;
            case MODEL_TIMEOUT -> HttpStatus.GATEWAY_TIMEOUT;
        };
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
            .body(new DraftError(error.failure().name()));
    }
}
