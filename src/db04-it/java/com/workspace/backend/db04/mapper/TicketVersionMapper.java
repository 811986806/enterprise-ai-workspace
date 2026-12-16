package com.workspace.backend.db04.mapper;

import java.util.UUID;
import org.apache.ibatis.annotations.Param;

public interface TicketVersionMapper {
    record Row(UUID org, UUID id, int revision, String message, int sourceRevision,
               String customer, String model, String orderClaim, String site, UUID assignee,
               String state, String reason, UUID actor, java.time.OffsetDateTime createdAt) {}

    int appendFirst(@Param("org") UUID org, @Param("id") UUID id, @Param("message") String message,
                    @Param("reason") String reason, @Param("actor") UUID actor);
    java.util.List<Row> history(@Param("org") UUID org, @Param("id") UUID id);
    Row revision(@Param("org") UUID org, @Param("id") UUID id, @Param("rev") int rev);
    Row latest(@Param("org") UUID org, @Param("id") UUID id);
    int appendNext(@Param("prior") Row prior, @Param("rev") int rev, @Param("message") String message,
                   @Param("source") int source, @Param("reason") String reason, @Param("actor") UUID actor);
}
