package com.backend.application.service.impl;

import com.backend.application.adapter.ai.ChapterChatGateway;
import com.backend.application.adapter.content.ChapterContentService;
import com.backend.application.adapter.repository.BookRepository;
import com.backend.application.adapter.repository.ChapterChatRepository;
import com.backend.application.adapter.repository.ChapterRepository;
import com.backend.application.adapter.repository.CustomerBookRepository;
import com.backend.application.adapter.repository.CustomerRepository;
import com.backend.application.dto.request.chat.ChapterChatMessageRequest;
import com.backend.application.dto.response.chat.ChapterChatConversationResponse;
import com.backend.application.dto.response.chat.ChapterChatMessageResponse;
import com.backend.application.mapper.ResponseMapper;
import com.backend.application.service.ChapterChatService;
import com.backend.domain.exception.BusinessException;
import com.backend.domain.model.Book;
import com.backend.domain.model.ChapterChatConversation;
import com.backend.domain.model.ChapterChatMessage;
import com.backend.domain.valueobject.BookStatus;
import com.backend.domain.valueobject.BusinessError;
import com.backend.domain.valueobject.PlaybackChapter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ChapterChatServiceImpl implements ChapterChatService {
    private static final int MAX_QUESTION_LENGTH = 2000;

    private final BookRepository bookRepository;
    private final ChapterRepository chapterRepository;
    private final CustomerRepository customerRepository;
    private final CustomerBookRepository customerBookRepository;
    private final ChapterChatRepository chapterChatRepository;
    private final ChapterContentService chapterContentService;
    private final ChapterChatGateway chapterChatGateway;
    private final ChapterChatProperties chapterChatProperties;
    private final ResponseMapper responseMapper;

    @Override
    public ChapterChatConversationResponse createChatConversation(Long customerId, Long bookId, Long chapterId) {
        ChapterScope scope = verifyChapterAccess(customerId, bookId, chapterId);
        loadChapterText(scope.chapterId());
        Instant now = Instant.now();
        ChapterChatConversation created = chapterChatRepository.createChatConversation(
                new ChapterChatConversation(
                        null,
                        customerId,
                        bookId,
                        chapterId,
                        now,
                        now
                )
        );
        return responseMapper.toChapterChatConversation(created);
    }

    @Override
    public List<ChapterChatConversationResponse> getChatConversations(Long customerId, Long bookId, Long chapterId) {
        verifyChapterAccess(customerId, bookId, chapterId);
        return chapterChatRepository.getChatConversations(customerId, bookId, chapterId)
                .stream()
                .map(responseMapper::toChapterChatConversation)
                .toList();
    }

    @Override
    public List<ChapterChatMessageResponse> getChatMessages(Long customerId, Long conversationId) {
        ChapterChatConversation conversation = findByIdAndCustomerId(customerId, conversationId);
        verifyChapterAccess(customerId, conversation.bookId(), conversation.chapterId());
        return chapterChatRepository.getChatMessages(conversationId)
                .stream()
                .map(responseMapper::toChapterChatMessage)
                .toList();
    }

    @Override
    public ChapterChatMessageResponse send(Long customerId, Long conversationId, ChapterChatMessageRequest request) {
        if (request == null
                || request.message() == null
                || request.message().isBlank()
                || request.message().length() > MAX_QUESTION_LENGTH) {
            throw new BusinessException(BusinessError.VALIDATION_FAILED);
        }

        ChapterChatConversation conversation = findByIdAndCustomerId(customerId, conversationId);
        ChapterScope scope = verifyChapterAccess(customerId, conversation.bookId(), conversation.chapterId());
        String chapterText = loadChapterText(scope.chapterId());
        String question = request.message().strip();

        ChapterChatGateway.Completion result = callAi(scope, chapterText, buildRecentHistory(conversationId), question);
        if (result == null || result.answer() == null || result.answer().isBlank()) {
            throw new BusinessException(BusinessError.CHAT_EMPTY_RESPONSE);
        }

        // Quyền truy cập hoặc trạng thái phát hành sách có thể đã thay đổi trong lúc chờ AI
        verifyChapterAccess(customerId, conversation.bookId(), conversation.chapterId());

        ChapterChatMessage saved = chapterChatRepository.saveMessage(
                conversationId,
                customerId,
                new ChapterChatMessage(
                        null,
                        conversationId,
                        question,
                        result.answer().strip(),
                        result.inputTokens(),
                        result.outputTokens(),
                        Instant.now()
                )
        );
        return responseMapper.toChapterChatMessage(saved);
    }

    private ChapterChatGateway.Completion callAi(
            ChapterScope scope,
            String chapterText,
            List<ChapterChatGateway.Turn> history,
            String question
    ) {
        try {
            return chapterChatGateway.answer(
                    new ChapterChatGateway.Prompt(
                            scope.bookTitle(),
                            scope.chapterTitle(),
                            chapterText,
                            history,
                            question
                    )
            );
        } catch (BusinessException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new BusinessException(BusinessError.CHAT_UNAVAILABLE);
        }
    }

    private ChapterChatConversation findByIdAndCustomerId(Long customerId, Long conversationId) {
        if (customerId == null) {
            throw new BusinessException(BusinessError.UNAUTHORIZED);
        }
        if (conversationId == null || conversationId <= 0) {
            throw new BusinessException(BusinessError.VALIDATION_FAILED);
        }
        return chapterChatRepository.findByIdAndCustomerId(conversationId, customerId)
                .orElseThrow(() -> new BusinessException(BusinessError.CHAT_CONVERSATION_NOT_FOUND));
    }

    private ChapterScope verifyChapterAccess(Long customerId, Long bookId, Long chapterId) {
        if (customerId == null) {
            throw new BusinessException(BusinessError.UNAUTHORIZED);
        }
        if (bookId == null || bookId <= 0 || chapterId == null || chapterId <= 0) {
            throw new BusinessException(BusinessError.VALIDATION_FAILED);
        }

        customerRepository.findById(customerId)
                .orElseThrow(() -> new BusinessException(BusinessError.USER_NOT_FOUND));

        // Truy vấn trực tiếp trạng thái để tránh đọc phải entity Book cũ trong OpenEntityManagerInView
        bookRepository.findStatusById(bookId)
                .filter(status -> status == BookStatus.PUBLISHED)
                .orElseThrow(() -> new BusinessException(BusinessError.BOOK_NOT_FOUND));

        Book book = bookRepository.findBookWithMetadataById(bookId)
                .orElseThrow(() -> new BusinessException(BusinessError.BOOK_NOT_FOUND));

        List<PlaybackChapter> playbackChapters = chapterRepository.findPlaybackChaptersByBookId(bookId);
        for (int index = 0; index < playbackChapters.size(); index++) {
            PlaybackChapter chapter = playbackChapters.get(index);
            if (chapter.id().equals(chapterId)) {
                if (index >= Book.FREE_PREVIEW_CHAPTERS
                        && !customerBookRepository.existsByCustomerIdAndBookId(customerId, bookId)) {
                    throw new BusinessException(BusinessError.FORBIDDEN);
                }
                return new ChapterScope(bookId, chapterId, book.getTitle(), chapter.title());
            }
        }
        throw new BusinessException(BusinessError.CHAPTER_NOT_FOUND);
    }

    private String loadChapterText(Long chapterId) {
        String text = chapterContentService.chatText(
                chapterRepository.findContentById(chapterId).orElse(null)
        );
        if (text.isBlank()) {
            throw new BusinessException(BusinessError.CHAT_CONTENT_EMPTY);
        }
        if (text.length() > chapterChatProperties.getMaxChapterCharacters()) {
            throw new BusinessException(BusinessError.CHAT_CONTEXT_TOO_LONG);
        }
        return text;
    }

    private List<ChapterChatGateway.Turn> buildRecentHistory(Long conversationId) {
        List<ChapterChatMessage> recentMessages =
                chapterChatRepository.recentMessages(conversationId, chapterChatProperties.getHistoryTurns());
        List<ChapterChatGateway.Turn> selectedTurns = new ArrayList<>();
        int remainingCharacters = chapterChatProperties.getMaxHistoryCharacters();

        for (ChapterChatMessage message : recentMessages) {
            int turnLength = message.message().length() + message.answer().length();
            if (turnLength > remainingCharacters) {
                break;
            }
            selectedTurns.add(new ChapterChatGateway.Turn(message.message(), message.answer()));
            remainingCharacters -= turnLength;
        }

        Collections.reverse(selectedTurns);
        return List.copyOf(selectedTurns);
    }

    private record ChapterScope(Long bookId, Long chapterId, String bookTitle, String chapterTitle) {
    }
}
