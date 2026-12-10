package com.backend.application.mapper;

import com.backend.application.dto.response.PageResponse;
import com.backend.application.dto.response.author.AuthorResponse;
import com.backend.application.dto.response.book.BookAuthorResponse;
import com.backend.application.dto.response.book.BookCategoryResponse;
import com.backend.application.dto.response.book.BookResponse;
import com.backend.application.dto.response.category.CategoryResponse;
import com.backend.application.dto.response.chapter.ChapterResponse;
import com.backend.application.dto.response.chapter.CustomerChapterResponse;
import com.backend.application.dto.response.chat.ChapterChatConversationResponse;
import com.backend.application.dto.response.chat.ChapterChatMessageResponse;
import com.backend.application.dto.response.customer.CustomerProfileResponse;
import com.backend.application.dto.response.file.FileResponse;
import com.backend.application.dto.response.payment.PaymentResponse;
import com.backend.application.dto.response.review.ReviewResponse;
import com.backend.application.dto.response.voice.VoiceResponse;
import com.backend.application.adapter.content.ChapterContentService;
import com.backend.application.adapter.storage.StorageService;
import com.backend.domain.exception.BusinessException;
import com.backend.domain.model.Author;
import com.backend.domain.model.Book;
import com.backend.domain.model.BookAuthor;
import com.backend.domain.model.BookCategory;
import com.backend.domain.model.BookStat;
import com.backend.domain.model.Category;
import com.backend.domain.model.CategoryStat;
import com.backend.domain.model.Chapter;
import com.backend.domain.model.ChapterChatConversation;
import com.backend.domain.model.ChapterChatMessage;
import com.backend.domain.model.Customer;
import com.backend.domain.exception.BusinessException;
import com.backend.domain.valueobject.BusinessError;
import com.backend.domain.model.Payment;
import com.backend.domain.model.Review;
import com.backend.domain.model.Voice;
import com.backend.domain.valueobject.PlaybackChapter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.function.Function;

/** Turns domain models into the responses use cases hand to the outside world. */
@Component
@RequiredArgsConstructor
public class ResponseMapper {

    private static final long SIGNED_URL_TTL_MINUTES = 60L;

    private final StorageService storageService;
    private final ChapterContentService chapterContentService;

    public <T, R> PageResponse<R> toPageResponse(PageResponse<T> page, Function<T, R> mapper) {
        return PageResponse.<R>builder()
            .content(mapList(page.getContent(), mapper))
            .total(page.getTotal())
            .totalPage(page.getTotalPage())
            .page(page.getPage())
            .pageSize(page.getPageSize())
            .build();
    }

    public FileResponse toFileResponse(String path) {
        if (path == null) {
            return null;
        }
        return FileResponse.builder().path(path).url(signUrl(path)).build();
    }

    public String signUrl(String path) {
        return storageService.createSignUrl(path, SIGNED_URL_TTL_MINUTES);
    }

    public CustomerChapterResponse toCustomerChapter(PlaybackChapter chapter) {
        String audio = chapter.audioUrl();
        return CustomerChapterResponse.builder()
                .id(chapter.id()).title(chapter.title()).chapterOrder(chapter.chapterOrder())
                .duration(chapter.duration()).status(chapter.status())
                .audioUrl(audio == null || audio.isBlank() ? null : signUrl(audio))
                .build();
    }

    public String resolveCustomerAvatarUrl(String avatarPath) {
        if (avatarPath == null || avatarPath.isBlank()) {
            return null;
        }
        if (avatarPath.startsWith("http://") || avatarPath.startsWith("https://")) {
            return avatarPath;
        }
        if (avatarPath.startsWith("customer-avatars/") || avatarPath.startsWith("images/")) {
            String signed = signUrl(avatarPath);
            if (signed == null || signed.equals(avatarPath)) {
                throw new BusinessException(BusinessError.ERROR_NOT_DEFINE);
            }
            return signed;
        }
        return null;
    }

    public CustomerProfileResponse toCustomerProfileResponse(Customer customer) {
        return CustomerProfileResponse.builder()
            .id(customer.getId())
            .email(customer.getEmail())
            .fullName(customer.getFullName())
            .avatarUrl(resolveCustomerAvatarUrl(customer.getAvatarUrl()))
            .build();
    }
    public BookResponse toBookResponse(Book book) {
        BookResponse.BookResponseBuilder response = BookResponse.builder()
            .id(book.getId())
            .title(book.getTitle())
            .price(book.getPrice())
            .description(book.getDescription())
            .coverImage(toFileResponse(book.getCoverImage()))
            .contentFile(toFileResponse(book.getContentFile()))
            .voice(book.getVoice() == null ? null : toVoiceResponse(book.getVoice()))
            .status(book.getStatus())
            .categories(mapList(book.getCategories(), this::toBookCategoryResponse))
            .authors(mapList(book.getAuthors(), this::toBookAuthorResponse))
            .chapters(mapList(book.getChapters(), this::toChapterResponse));
        if (book instanceof BookStat stat) {
            response.averageRating(stat.getAverageRating()).ratingCount(stat.getRatingCount())
                .purchases(stat.getPurchases()).previousPurchases(stat.getPreviousPurchases());
        }
        return response.build();
    }

    /**
     * chỉ hiển thị thông tin công khai
     */
    public BookResponse toBookCardResponse(BookStat book) {
        return BookResponse.builder()
            .id(book.getId())
            .title(book.getTitle())
            .price(book.getPrice())
            .status(book.getStatus())
            .coverImage(toFileResponse(book.getCoverImage()))
            .averageRating(book.getAverageRating())
            .ratingCount(book.getRatingCount())
            .authors(mapList(book.getAuthors(), link -> BookAuthorResponse.builder()
                .id(link.getId())
                .author(AuthorResponse.builder().id(link.getAuthor().getId())
                    .fullName(link.getAuthor().getFullName()).build())
                .build()))
            .categories(mapList(book.getCategories(), link -> BookCategoryResponse.builder()
                .id(link.getId()).category(CategoryResponse.builder().id(link.getCategory().getId())
                    .name(link.getCategory().getName()).build()).build()))
            .build();
    }

    public VoiceResponse toVoiceResponse(Voice voice) {
        return VoiceResponse.builder()
                .id(voice.getId())
                .name(voice.getName())
                .description(voice.getDescription())
                .exampleAudio(toFileResponse(voice.getExampleAudio()))
                .build();
    }

    public ChapterResponse toChapterResponse(Chapter chapter) {
        return ChapterResponse.builder()
                .id(chapter.getId())
                .title(chapter.getTitle())
                .chapterOrder(chapter.getChapterOrder())
                .duration(chapter.getDuration())
                .audioUrl(signAudio(chapter.getAudioUrl()))
                .content(signImages(chapter.getContent()))
                .readingSpeed(chapter.getReadingSpeed())
                .status(chapter.getStatus())
                .build();
    }

    /** Audio lưu đường dẫn trên storage; client cần URL ký có thời hạn để phát. */
    private String signAudio(String audioPath) {
        return audioPath == null || audioPath.isBlank() ? null : signUrl(audioPath);
    }

    private String signImages(String content) {
        try {
            return chapterContentService.withImageUrls(content, this::signUrl);
        } catch (BusinessException e) {
            // Một tài liệu hỏng không được làm cả cuốn sách không đọc được; editor tự báo lỗi khi mở chương đó.
            return content;
        }
    }

    public AuthorResponse toAuthorResponse(Author author) {
        return AuthorResponse.builder()
                .id(author.getId())
                .fullName(author.getFullName())
                .avatar(toFileResponse(author.getAvatar()))
                .bio(author.getBio())
                .build();
    }

    public CategoryResponse toCategoryResponse(Category category) {
        CategoryResponse.CategoryResponseBuilder response = CategoryResponse.builder()
                .id(category.getId())
                .name(category.getName())
                .description(category.getDescription());
        if (category instanceof CategoryStat stat) {
            response.purchases(stat.getPurchases()).previousPurchases(stat.getPreviousPurchases());
        }
        return response.build();
    }

    public ReviewResponse toReviewResponse(Review review) {
        Customer customer = review.getCustomer();
        Long customerId = customer == null ? null : customer.getId();
        String customerName = customer == null ? null : customer.getFullName();
        if (customerName == null || customerName.isBlank()) customerName = "Bạn đọc";
        String customerAvatar = customer == null ? null : customer.getAvatarUrl();
        return ReviewResponse.builder()
                .id(review.getId())
                .bookId(review.getBook() == null ? null : review.getBook().getId())
                .rate(review.getRate())
                .rating(review.getRate())
                .content(review.getContent())
                .comment(review.getContent())
                .createAt(review.getCreateAt())
                .createdAt(review.getCreateAt())
                .customerId(customerId)
                .userId(customerId)
                .customerName(customerName)
                .userName(customerName)
                .customerAvatar(customerAvatar)
                .userAvatar(customerAvatar)
                .verifiedPurchase(review.isVerifiedPurchase())
                .build();
    }

    public PaymentResponse toPaymentResponse(Payment payment, Book book) {
        String cover = book.getCoverImage();
        return PaymentResponse.builder()
                .id(payment.getId())
                .paymentId(payment.getId())
                .paymentCode(payment.getPaymentCode())
                .orderCode(payment.getPaymentCode())
                .customerId(payment.getCustomerId())
                .bookId(payment.getBookId())
                .bookTitle(book.getTitle())
                .bookCover(cover == null || cover.isBlank() ? cover : signUrl(cover))
                .amount(payment.getAmount())
                .status(payment.getStatus())
                .paymentStatus(payment.getStatus())
                .paidAt(payment.getPaidAt())
                .createdAt(payment.getCreatedAt())
                .build();
    }

    private BookAuthorResponse toBookAuthorResponse(BookAuthor bookAuthor) {
        return BookAuthorResponse.builder()
                .id(bookAuthor.getId())
                .author(bookAuthor.getAuthor() == null ? null : toAuthorResponse(bookAuthor.getAuthor()))
                .build();
    }

    private BookCategoryResponse toBookCategoryResponse(BookCategory bookCategory) {
        return BookCategoryResponse.builder()
                .id(bookCategory.getId())
                .category(bookCategory.getCategory() == null ? null : toCategoryResponse(bookCategory.getCategory()))
                .build();
    }

    private static <T, R> List<R> mapList(List<T> items, Function<T, R> mapper) {
        return items == null ? null : items.stream().map(mapper).toList();
    }

    public ChapterChatConversationResponse toChapterChatConversation(ChapterChatConversation conversation) {
        return new ChapterChatConversationResponse(
                conversation.id(),
                conversation.bookId(),
                conversation.chapterId(),
                conversation.createdAt(),
                conversation.updatedAt());
    }

    public ChapterChatMessageResponse toChapterChatMessage(ChapterChatMessage message) {
        return new ChapterChatMessageResponse(
                message.id(),
                message.message(),
                message.answer(),
                message.inputTokens(),
                message.outputTokens(),
                message.createdAt());
    }
}
