package com.workspace.backend;

import java.util.Collections;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TicketDraftValidatorTests {
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void acceptsAtMostTwoItems(int count) {
        var draft = new TicketDraft("摘要", Collections.nCopies(count, "缺项"), "回复");
        assertDoesNotThrow(() -> TicketDraftValidator.validate(draft));
    }

    @ParameterizedTest
    @ValueSource(ints = {3, 4, 100})
    void rejectsExcessItemsEvenWhenTheirTextIsIdentical(int count) {
        var draft = new TicketDraft("摘要", Collections.nCopies(count, "缺项"), "回复");
        assertThrows(IllegalArgumentException.class, () -> TicketDraftValidator.validate(draft));
    }
}
