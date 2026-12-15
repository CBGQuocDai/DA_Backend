package com.backend.infrastructure.persistence.adapter;

import com.backend.application.adapter.repository.ChapterChatRepository;
import com.backend.domain.exception.BusinessException;
import com.backend.domain.model.ChatConversation;
import com.backend.domain.model.ChatMessage;
import com.backend.domain.valueobject.BusinessError;
import com.backend.infrastructure.persistence.entity.JpaChatConversationEntity;
import com.backend.infrastructure.persistence.entity.JpaChatMessageEntity;
import com.backend.infrastructure.persistence.mapper.ChapterChatMapper;
import com.backend.infrastructure.persistence.repository.JpaChatConversationRepository;
import com.backend.infrastructure.persistence.repository.JpaChatMessageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChapterChatRepositoryAdapter implements ChapterChatRepository {
    private final JpaChatConversationRepository jpaConversationRepository;
    private final JpaChatMessageRepository jpaMessageRepository;
    private final ChapterChatMapper chapterChatMapper;

    @Override
    @Transactional
    public ChatConversation createChatConversation(ChatConversation conversation) {
        JpaChatConversationEntity entity = chapterChatMapper.toConversationEntity(conversation);
        JpaChatConversationEntity savedEntity = jpaConversationRepository.save(entity);
        return chapterChatMapper.toConversationDomain(savedEntity);
    }

    @Override
    public Optional<ChatConversation> findByIdAndCustomerId(Long id, Long customerId) {
        return jpaConversationRepository.findByIdAndCustomerId(id, customerId)
                .map(chapterChatMapper::toConversationDomain);
    }

    @Override
    public List<ChatConversation> getChatConversations(
            Long customerId, Long bookId, Long chapterId) {
        return jpaConversationRepository
                .findByCustomerIdAndBookIdAndChapterId(
                        customerId,
                        bookId,
                        chapterId,
                        Sort.by(Sort.Direction.DESC, "createdAt", "id")
                )
                .stream()
                .map(chapterChatMapper::toConversationDomain)
                .toList();
    }

    @Override
    public List<ChatMessage> getChatMessages(Long conversationId) {
        return jpaMessageRepository.findByConversationId(
                        conversationId,
                        Sort.by("createdAt", "id"),
                        Limit.unlimited()
                )
                .stream()
                .map(chapterChatMapper::toMessageDomain)
                .toList();
    }

    @Override
    public List<ChatMessage> recentMessages(Long conversationId, int limit) {
        if (limit <= 0) {
            return List.of();
        }
        return jpaMessageRepository.findByConversationId(
                        conversationId,
                        Sort.by(Sort.Direction.DESC, "createdAt", "id"),
                        Limit.of(limit)
                )
                .stream()
                .map(chapterChatMapper::toMessageDomain)
                .toList();
    }

    @Override
    @Transactional
    public ChatMessage saveMessage(Long conversationId, Long customerId, ChatMessage message) {
        JpaChatConversationEntity conversation = jpaConversationRepository
                .findByIdAndCustomerId(conversationId, customerId)
                .orElseThrow(() -> new BusinessException(BusinessError.CHAT_CONVERSATION_NOT_FOUND));

        JpaChatMessageEntity saved = jpaMessageRepository.save(chapterChatMapper.toMessageEntity(message));
        conversation.setUpdatedAt(saved.getCreatedAt());
        return chapterChatMapper.toMessageDomain(saved);
    }
}
