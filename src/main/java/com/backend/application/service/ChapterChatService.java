package com.backend.application.service;

import com.backend.application.dto.request.chat.ChapterChatMessageRequest;
import com.backend.application.dto.response.chat.ChapterChatConversationResponse;
import com.backend.application.dto.response.chat.ChapterChatMessageResponse;

import java.util.List;

public interface ChapterChatService {

    ChapterChatConversationResponse createChatConversation(Long customerId, Long bookId, Long chapterId);

    List<ChapterChatConversationResponse> getChatConversations(Long customerId, Long bookId, Long chapterId);

    List<ChapterChatMessageResponse> getChatMessages(Long customerId, Long conversationId);

    ChapterChatMessageResponse send(Long customerId, Long conversationId, ChapterChatMessageRequest request);
}
