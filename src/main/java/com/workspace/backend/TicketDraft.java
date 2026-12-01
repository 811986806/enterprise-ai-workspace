package com.workspace.backend;

import java.util.List;

// 草稿由摘要、待补信息和回复正文组成。
record TicketDraft(String summary, List<String> missingInformation, String replyDraft) {}
