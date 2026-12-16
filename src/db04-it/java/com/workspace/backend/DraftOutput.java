package com.workspace.backend;

// 专项源集复用包内解析契约，保留未经修剪的候选正文。
public final class DraftOutput {
    // 静态桥无需上下文。
    private DraftOutput() {}

    public static String validatedReply(String raw) {
        var draft = TicketDraftParser.parse(raw);
        TicketDraftValidator.validate(draft);
        return draft.replyDraft();
    }
}
