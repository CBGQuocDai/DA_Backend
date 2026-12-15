package com.backend.application.adapter.repository;

import com.backend.domain.model.ChatConversation;
import com.backend.domain.model.ChatMessage;

import java.util.List;
import java.util.Optional;

public interface ChapterChatRepository {

    ChatConversation createChatConversation(ChatConversation conversation);

    Optional<ChatConversation> findByIdAndCustomerId(Long id, Long customerId);

    List<ChatConversation> getChatConversations(Long customerId, Long bookId, Long chapterId);

    List<ChatMessage> getChatMessages(Long conversationId);

    List<ChatMessage> recentMessages(Long conversationId, int limit);

    ChatMessage saveMessage(Long conversationId, Long customerId, ChatMessage message);
}
