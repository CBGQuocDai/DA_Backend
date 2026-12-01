package com.backend.infrastructure.persistence.mapper;

import com.backend.domain.model.ChapterChatConversation;
import com.backend.domain.model.ChapterChatMessage;
import com.backend.infrastructure.persistence.entity.JpaChapterChatConversationEntity;
import com.backend.infrastructure.persistence.entity.JpaChapterChatMessageEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface ChapterChatMapper {

    ChapterChatConversation toConversationDomain(JpaChapterChatConversationEntity entity);

    @Mapping(target = "customer", ignore = true)
    @Mapping(target = "book", ignore = true)
    @Mapping(target = "chapter", ignore = true)
    JpaChapterChatConversationEntity toConversationEntity(ChapterChatConversation domain);

    ChapterChatMessage toMessageDomain(JpaChapterChatMessageEntity entity);

    @Mapping(target = "conversation", ignore = true)
    JpaChapterChatMessageEntity toMessageEntity(ChapterChatMessage domain);
}
