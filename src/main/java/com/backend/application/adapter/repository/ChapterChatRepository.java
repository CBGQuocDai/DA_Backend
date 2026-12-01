package com.backend.application.adapter.repository;

import com.backend.domain.model.ChapterChatConversation;
import com.backend.domain.model.ChapterChatMessage;

import java.util.List;
import java.util.Optional;

public interface ChapterChatRepository {

    ChapterChatConversation createChatConversation(ChapterChatConversation conversation);

    Optional<ChapterChatConversation> findByIdAndCustomerId(Long id, Long customerId);

    List<ChapterChatConversation> getChatConversations(Long customerId, Long bookId, Long chapterId);

    List<ChapterChatMessage> getChatMessages(Long conversationId);

    List<ChapterChatMessage> recentMessages(Long conversationId, int limit);

    ChapterChatMessage saveMessage(Long conversationId, Long customerId, ChapterChatMessage message);
}
