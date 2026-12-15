package com.backend.domain.model;

import java.time.Instant;

public record ChatConversation(
        Long id,
        Long customerId,
        Long bookId,
        Long chapterId,
        Instant createdAt,
        Instant updatedAt) {
}
