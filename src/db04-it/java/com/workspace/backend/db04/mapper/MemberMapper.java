package com.workspace.backend.db04.mapper;

import java.util.UUID;
import org.apache.ibatis.annotations.Param;

public interface MemberMapper {
    record Row(UUID id, String role, boolean enabled) {}

    String bind(@Param("org") String org);
    Row resolve(@Param("org") UUID org, @Param("subject") String subject);
    boolean lock(@Param("org") UUID org, @Param("actor") UUID actor);
    int backendPid();
}
