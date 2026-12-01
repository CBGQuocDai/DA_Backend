package com.backend.infrastructure.persistence.repository;

import com.backend.infrastructure.persistence.entity.JpaChapterChatMessageEntity;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface JpaChapterChatMessageRepository extends JpaRepository<JpaChapterChatMessageEntity, Long> {

    List<JpaChapterChatMessageEntity> findByConversationId(Long conversationId, Sort sort, Limit limit);
}
