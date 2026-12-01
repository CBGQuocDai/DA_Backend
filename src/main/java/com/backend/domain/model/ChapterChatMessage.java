package com.backend.domain.model;

import java.time.Instant;

/** Một lượt hỏi của người đọc kèm câu trả lời AI đã hoàn tất. */
public record ChapterChatMessage(
        Long id,
        Long conversationId,
        String message,
        String answer,
        Integer inputTokens,
        Integer outputTokens,
        Instant createdAt) {
}
