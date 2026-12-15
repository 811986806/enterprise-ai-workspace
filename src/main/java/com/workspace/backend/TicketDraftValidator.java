package com.workspace.backend;

final class TicketDraftValidator {
    private static final int MAX_MISSING_ITEMS = 2;

    // 静态校验工具，禁止实例化。
    private TicketDraftValidator() {}

    // 仅检查解析后的缺项数量，不改写草稿或判断文本语义。
    static void validate(TicketDraft draft) {
        if (draft.missingInformation().size() > MAX_MISSING_ITEMS) {
            throw new IllegalArgumentException("Too many missing information items");
        }
    }
}
