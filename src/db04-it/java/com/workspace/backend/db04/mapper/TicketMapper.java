package com.workspace.backend.db04.mapper;

import java.util.UUID;
import org.apache.ibatis.annotations.Param;

public interface TicketMapper {
    record Row(UUID org, UUID id, String number, int firstRev, long lockRev,
               java.time.OffsetDateTime createdAt) {}

    Row create(@Param("org") UUID org, @Param("number") String number);
    Row find(@Param("org") UUID org, @Param("id") UUID id);
    Row findStable(@Param("org") UUID org, @Param("id") UUID id);
    int advanceLock(@Param("org") UUID org, @Param("id") UUID id, @Param("expectedLock") long expectedLock);
}
