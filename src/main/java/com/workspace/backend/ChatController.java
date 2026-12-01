package com.workspace.backend;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ChatController {
    private final ChatService chatService;

    ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    record TicketDraftRequest(String customerMessage) {}
    record DraftError(String code) {}

    // 接收工单原文，调用服务并返回草稿。
    @PostMapping("/api/ticket-drafts")
    ResponseEntity<ChatService.TicketDraft> createDraft(@RequestBody TicketDraftRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(chatService.createDraft(request.customerMessage()));
    }

    @ExceptionHandler(ChatService.DraftFailure.class)
    ResponseEntity<DraftError> handleFailure(ChatService.DraftFailure error) {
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