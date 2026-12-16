package com.workspace.backend.db04;

import java.util.List;
import java.util.UUID;
import java.time.OffsetDateTime;

record TicketHistoryView(UUID id, String number, long lockRev, List<Version> history) {
    record Version(int revision, int sourceRevision, String message, String state, OffsetDateTime createdAt) {}
}
