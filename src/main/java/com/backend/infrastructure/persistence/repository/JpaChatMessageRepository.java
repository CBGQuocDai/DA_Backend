package com.backend.infrastructure.persistence.repository;

import com.backend.infrastructure.persistence.entity.JpaChatMessageEntity;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface JpaChatMessageRepository extends JpaRepository<JpaChatMessageEntity, Long> {

    List<JpaChatMessageEntity> findByConversationId(Long conversationId, Sort sort, Limit limit);
}
