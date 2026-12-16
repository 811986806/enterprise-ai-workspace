package com.workspace.backend.db04.mapper;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Param;

public interface DraftMapper {
    record Draft(UUID org, UUID ticket, int number, int revision, String kind, String body,
                 Integer parent, UUID author, OffsetDateTime created) {}
    record Review(UUID org, UUID ticket, int number, int revision, int draft, String decision,
                  UUID reviewer, String reason, OffsetDateTime created) {}

    Integer lockRoot(@Param("org") UUID org, @Param("ticket") UUID ticket);
    int draftHead(@Param("org") UUID org, @Param("ticket") UUID ticket);
    int reviewHead(@Param("org") UUID org, @Param("ticket") UUID ticket);
    Draft manualHead(@Param("org") UUID org, @Param("ticket") UUID ticket, @Param("rev") int rev);
    Draft source(@Param("org") UUID org, @Param("ticket") UUID ticket, @Param("number") int number);
    boolean decided(@Param("org") UUID org, @Param("ticket") UUID ticket, @Param("number") int number);
    int insertDraft(Draft draft);
    int insertReview(Review review);
    List<Draft> drafts(@Param("org") UUID org, @Param("ticket") UUID ticket);
    List<Review> reviews(@Param("org") UUID org, @Param("ticket") UUID ticket);
}
