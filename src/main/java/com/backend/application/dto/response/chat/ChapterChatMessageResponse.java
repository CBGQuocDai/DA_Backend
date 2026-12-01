package com.backend.application.dto.response.chat;

import java.time.Instant;

public record ChapterChatMessageResponse(
        Long id,
        String message,
        String answer,
        Integer inputTokens,
        Integer outputTokens,
        Instant createdAt) {
}
