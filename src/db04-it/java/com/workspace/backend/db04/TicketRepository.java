package com.workspace.backend.db04;

import java.util.Optional;
import java.util.UUID;

interface TicketRepository {
    UUID lockReviewer(TrustedActor identity);
    UUID lockActor(TrustedActor identity);
    UUID create(UUID org, UUID actor, CreateTicketCommand command);
    TicketApplicationService.AppendedVersion append(UUID org, UUID actor,
                                                     TicketApplicationService.AppendVersion command);
    Optional<TicketHistoryView> history(UUID org, UUID id, UUID actor);
}
