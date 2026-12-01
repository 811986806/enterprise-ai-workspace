package com.workspace.backend;

import org.springframework.ai.chat.client.ChatClient;

final class SpringAiDraftModel {
    private final ChatClient chatClient;

    // 保存注入的客户端，用于发起生成请求。
    SpringAiDraftModel(ChatClient chatClient) {
        this.chatClient = chatClient;
    }

    String generate(String customerMessage) {
        // 创建提示词，分别填入客服规则与原文参数。
        return chatClient.prompt()
            .system("""
                你为企业设备售后客服起草回复。只使用客户原文中的事实，保留紧急时限。
                只追问缺失的信息，未核实前不承诺换货。
                返回包含 summary、missingInformation 和 replyDraft 的 JSON 对象。
                没有缺项时，missingInformation 返回空数组。
                """)
            .user(u -> u.text("请分析以下客户原文：{customerMessage}")
                .param("customerMessage", customerMessage))
            .call()
            .content();
    }
}