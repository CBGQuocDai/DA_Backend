package com.backend.infrastructure.persistence.repository;

import com.backend.infrastructure.persistence.entity.JpaChapterChatConversationEntity;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface JpaChapterChatConversationRepository extends JpaRepository<JpaChapterChatConversationEntity, Long> {

    Optional<JpaChapterChatConversationEntity> findByIdAndCustomerId(Long id, Long customerId);

    List<JpaChapterChatConversationEntity> findByCustomerIdAndBookIdAndChapterId(
            Long customerId, Long bookId, Long chapterId, Sort sort);
}
