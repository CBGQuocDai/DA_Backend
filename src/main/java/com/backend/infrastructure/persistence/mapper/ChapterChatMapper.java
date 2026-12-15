package com.backend.infrastructure.persistence.mapper;

import com.backend.domain.model.ChatConversation;
import com.backend.domain.model.ChatMessage;
import com.backend.infrastructure.persistence.entity.JpaChatConversationEntity;
import com.backend.infrastructure.persistence.entity.JpaChatMessageEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface ChapterChatMapper {

    ChatConversation toConversationDomain(JpaChatConversationEntity entity);

    @Mapping(target = "customer", ignore = true)
    @Mapping(target = "book", ignore = true)
    @Mapping(target = "chapter", ignore = true)
    JpaChatConversationEntity toConversationEntity(ChatConversation domain);

    ChatMessage toMessageDomain(JpaChatMessageEntity entity);

    @Mapping(target = "conversation", ignore = true)
    JpaChatMessageEntity toMessageEntity(ChatMessage domain);
}
