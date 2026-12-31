package com.developershub.backend.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.developershub.backend.entity.Bookmark;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

@Schema(description = "A bookmarked opportunity in your saved list")
public class BookmarkResponse {

    private Long opportunityId;
    private String title;
    private String organization;
    private String type;
    private LocalDateTime deadline;
    private LocalDateTime bookmarkedAt;

    public BookmarkResponse(Bookmark bookmark) {
        this.opportunityId = bookmark.getOpportunity().getId();
        this.title = bookmark.getOpportunity().getTitle();
        this.organization = bookmark.getOpportunity().getOrganization();
        this.type = bookmark.getOpportunity().getType();
        this.deadline = bookmark.getOpportunity().getDeadline();
        this.bookmarkedAt = bookmark.getCreatedAt();
    }

    public Long getOpportunityId() {
        return opportunityId;
    }

    public String getTitle() {
        return title;
    }

    public String getOrganization() {
        return organization;
    }

    public String getType() {
        return type;
    }

    public LocalDateTime getDeadline() {
        return deadline;
    }

    public LocalDateTime getBookmarkedAt() {
        return bookmarkedAt;
    }

    /** Use the same server zone as the LocalDateTime.now() listing filter. */
    public Instant getDeadlineInstant() {
        return deadline == null ? null : deadline.atZone(ZoneId.systemDefault()).toInstant();
    }
}
