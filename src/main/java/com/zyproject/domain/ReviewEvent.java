package com.zyproject.domain;

import java.time.Instant;

public record ReviewEvent(long id, long articleId, long reviewerId, ReviewDecision decision,
                          String reason, Instant createdAt) {
    public ReviewEvent {
        if (decision == null) {
            throw new IllegalArgumentException("review decision is required");
        }
        reason = reason == null ? "" : reason;
    }
}
