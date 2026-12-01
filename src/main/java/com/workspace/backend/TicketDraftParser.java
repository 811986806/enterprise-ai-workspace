package com.workspace.backend;

import java.util.ArrayList;
import java.util.List;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

final class TicketDraftParser {
    // 初始化 JSON 解析器，拒绝尾随的第二段内容。
    private static final JsonMapper JSON = JsonMapper.builder()
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .build();

    // 工具类只提供解析方法，不创建实例。
    private TicketDraftParser() {}

    static TicketDraft parse(String output) {
        if (output == null || output.isBlank()) {
            throw new IllegalArgumentException("Empty model output");
        }
        JsonNode root;
        try {
            root = JSON.readTree(output);
        } catch (JacksonException ex) {
            throw new IllegalArgumentException("Invalid JSON", ex);
        }
        if (root == null || !root.isObject()) {
            throw new IllegalArgumentException("Expected an object");
        }
        JsonNode missing = root.get("missingInformation");
        if (missing == null || !missing.isArray()) {
            throw new IllegalArgumentException("Expected missingInformation array");
        }
        // 创建待补信息列表，只收录校验过的文本。
        List<String> items = new ArrayList<>();
        for (JsonNode item : missing) {
            items.add(nonBlankText(item));
        }
        // 用三个已校验字段创建草稿对象。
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
