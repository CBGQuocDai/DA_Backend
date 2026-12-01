package com.backend.application.dto.response.chat;

import java.time.Instant;

public record ChapterChatConversationResponse(
        Long id,
        Long bookId,
        Long chapterId,
        Instant createdAt,
        Instant updatedAt) {
}
