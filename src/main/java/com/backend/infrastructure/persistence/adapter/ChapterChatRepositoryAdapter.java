package com.backend.infrastructure.persistence.adapter;

import com.backend.application.adapter.repository.ChapterChatRepository;
import com.backend.domain.exception.BusinessException;
import com.backend.domain.model.ChapterChatConversation;
import com.backend.domain.model.ChapterChatMessage;
import com.backend.domain.valueobject.BusinessError;
import com.backend.infrastructure.persistence.entity.JpaChapterChatConversationEntity;
import com.backend.infrastructure.persistence.entity.JpaChapterChatMessageEntity;
import com.backend.infrastructure.persistence.mapper.ChapterChatMapper;
import com.backend.infrastructure.persistence.repository.JpaChapterChatConversationRepository;
import com.backend.infrastructure.persistence.repository.JpaChapterChatMessageRepository;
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
    private final JpaChapterChatConversationRepository jpaConversationRepository;
    private final JpaChapterChatMessageRepository jpaMessageRepository;
    private final ChapterChatMapper chapterChatMapper;

    @Override
    @Transactional
    public ChapterChatConversation createChatConversation(ChapterChatConversation conversation) {
        JpaChapterChatConversationEntity entity = chapterChatMapper.toConversationEntity(conversation);
        JpaChapterChatConversationEntity savedEntity = jpaConversationRepository.save(entity);
        return chapterChatMapper.toConversationDomain(savedEntity);
    }

    @Override
    public Optional<ChapterChatConversation> findByIdAndCustomerId(Long id, Long customerId) {
        return jpaConversationRepository.findByIdAndCustomerId(id, customerId)
                .map(chapterChatMapper::toConversationDomain);
    }

    @Override
    public List<ChapterChatConversation> getChatConversations(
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
    public List<ChapterChatMessage> getChatMessages(Long conversationId) {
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
    public List<ChapterChatMessage> recentMessages(Long conversationId, int limit) {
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
    public ChapterChatMessage saveMessage(Long conversationId, Long customerId, ChapterChatMessage message) {
        JpaChapterChatConversationEntity conversation = jpaConversationRepository
                .findByIdAndCustomerId(conversationId, customerId)
                .orElseThrow(() -> new BusinessException(BusinessError.CHAT_CONVERSATION_NOT_FOUND));

        JpaChapterChatMessageEntity saved = jpaMessageRepository.save(chapterChatMapper.toMessageEntity(message));
        conversation.setUpdatedAt(saved.getCreatedAt());
        return chapterChatMapper.toMessageDomain(saved);
    }
}
