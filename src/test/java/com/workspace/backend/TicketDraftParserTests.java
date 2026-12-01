package com.workspace.backend;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TicketDraftParserTests {
    private static final String VALID = """
        {"summary":"打印机断连","missingInformation":["连接方式"],"replyDraft":"请提供连接方式。"}
        """;

    @Test
    void parsesAllDraftFields() {
        assertEquals(new TicketDraft("打印机断连", List.of("连接方式"), "请提供连接方式。"),
            TicketDraftParser.parse(VALID));
    }

    @Test
    void acceptsExplicitEmptyArray() {
        assertEquals(List.of(),
            TicketDraftParser.parse(VALID.replace("[\"连接方式\"]", "[]")).missingInformation());
    }

    @Test
    void rejectsMissingNullOrNonArrayInformation() {
        assertInvalid(VALID.replace("\"missingInformation\":[\"连接方式\"],", ""));
        assertInvalid(VALID.replace("[\"连接方式\"]", "null"));
        assertInvalid(VALID.replace("[\"连接方式\"]", "\"连接方式\""));
    }

    @Test
    void rejectsNonTextOrBlankInformationItems() {
        assertInvalid(VALID.replace("[\"连接方式\"]", "[123]"));
        assertInvalid(VALID.replace("[\"连接方式\"]", "[\"   \"]"));
    }

    @Test
    void rejectsMissingOrBlankRequiredText() {
        assertInvalid(VALID.replace("\"summary\":\"打印机断连\",", ""));
        assertInvalid(VALID.replace("请提供连接方式。", "   "));
    }

    @Test
    void rejectsMalformedAndSecondJsonDocuments() {
        assertInvalid("{");
        assertInvalid(VALID + "{}");
    }

    @Test
    void rejectsEmptyAndNonObjectOutput() {
        assertInvalid(null);
        assertInvalid(" ");
        assertInvalid("[]");
    }

    private static void assertInvalid(String value) {
        assertThrows(IllegalArgumentException.class, () -> TicketDraftParser.parse(value));
    }
}
