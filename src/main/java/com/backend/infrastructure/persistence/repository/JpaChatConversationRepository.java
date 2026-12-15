package com.backend.infrastructure.persistence.repository;

import com.backend.infrastructure.persistence.entity.JpaChatConversationEntity;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface JpaChatConversationRepository extends JpaRepository<JpaChatConversationEntity, Long> {

    Optional<JpaChatConversationEntity> findByIdAndCustomerId(Long id, Long customerId);

    List<JpaChatConversationEntity> findByCustomerIdAndBookIdAndChapterId(
            Long customerId, Long bookId, Long chapterId, Sort sort);
}
