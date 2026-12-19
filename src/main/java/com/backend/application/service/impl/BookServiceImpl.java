package com.backend.application.service.impl;

import com.backend.application.adapter.async.BackgroundJobRunner;
import com.backend.application.adapter.repository.BookFavoriteRepository;
import com.backend.application.adapter.repository.CustomerBookRepository;
import com.backend.application.adapter.repository.ListenProgressRepository;
import com.backend.application.adapter.repository.PaymentRepository;
import com.backend.application.adapter.repository.ReviewRepository;
import com.backend.application.adapter.transaction.TransactionRunner;

import com.backend.application.adapter.content.ChapterContentService;
import com.backend.application.adapter.ocr.OcrBlock;
import com.backend.application.adapter.ocr.OcrService;
import com.backend.application.adapter.realtime.AdminEventPublisher;
import com.backend.application.adapter.repository.BookRepository;
import com.backend.application.adapter.repository.CustomerRepository;
import com.backend.application.adapter.repository.ChapterRepository;
import com.backend.application.adapter.storage.StorageService;
import com.backend.application.dto.request.book.BookRequest;
import com.backend.application.dto.response.PageResponse;
import com.backend.application.dto.response.book.BookResponse;
import com.backend.application.dto.response.book.CustomerBookOverviewResponse;
import com.backend.application.dto.response.chapter.CustomerChapterResponse;
import com.backend.application.mapper.OcrChapterMapper;
import com.backend.application.mapper.ResponseMapper;
import com.backend.application.service.BookService;
import com.backend.application.service.FileManagementService;
import com.backend.domain.exception.BusinessException;
import com.backend.domain.model.Author;
import com.backend.domain.model.Book;
import com.backend.domain.model.BookAuthor;
import com.backend.domain.model.BookCategory;
import com.backend.domain.model.BookStat;
import com.backend.domain.model.Category;
import com.backend.domain.model.Chapter;
import com.backend.domain.model.CustomerBook;
import com.backend.domain.model.Voice;
import com.backend.domain.service.ContentBasedScorer;
import com.backend.domain.valueobject.BestsellerPeriod;
import com.backend.domain.valueobject.BookStatus;
import com.backend.domain.valueobject.BusinessError;
import com.backend.domain.valueobject.UploadType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.UUID;


@Service
@RequiredArgsConstructor
@Slf4j
public class BookServiceImpl implements BookService {

    /** Định dạng ảnh OCR được lưu lên storage, ánh xạ mime type -> đuôi file; định dạng khác bị bỏ qua. */
    private static final Map<String, String> OCR_IMAGE_EXTENSIONS = Map.of(
            "image/png", "png", "image/jpeg", "jpg", "image/webp", "webp", "image/gif", "gif");
    private static final int MAX_RECOMMENDATION_LIMIT = 30;
    /** Số sách ứng viên tối đa (mới nhất trước) được chấm điểm khi gợi ý content-based. */
    private static final int RECOMMENDATION_CANDIDATE_POOL = 300;
    private static final int MAX_BESTSELLER_PAGE_SIZE = 100;

    private final BookRepository bookRepository;
    private final CustomerRepository customerRepository;
    private final ChapterRepository chapterRepository;
    private final ChapterContentService chapterContentService;
    private final StorageService storageService;
    private final OcrService ocrService;
    private final OcrChapterMapper ocrChapterMapper;
    private final AdminEventPublisher adminEventPublisher;
    private final TransactionRunner transactionRunner;
    private final BackgroundJobRunner backgroundJobRunner;
    private final CustomerBookRepository customerBookRepository;
    private final PaymentRepository paymentRepository;
    private final ReviewRepository reviewRepository;
    private final BookFavoriteRepository bookFavoriteRepository;
    private final ListenProgressRepository listenProgressRepository;
    private final FileManagementService fileManagementService;
    private final ResponseMapper responseMapper;
    private final ContentBasedScorer contentBasedScorer = new ContentBasedScorer();

    // Gợi ý sách cá nhân hóa theo content-based; tự động bù sách mới nếu chưa đủ số lượng
    @Override
    @Transactional(readOnly = true)
    public List<BookResponse> getCustomerRecommendations(Long customerId, int limit) {
        validateRecommendationLimit(limit);
        if (customerId == null) throw new BusinessException(BusinessError.UNAUTHORIZED);
        if (customerRepository.findById(customerId).isEmpty()) throw new BusinessException(BusinessError.USER_NOT_FOUND);

        var books = new ArrayList<>(findContentBasedRecommendations(customerId, limit));
        if (books.size() < limit) {
            var selectedIds = books.stream().map(BookStat::getId).collect(Collectors.toSet());
            books.addAll(bookRepository.findNewestRecommendationsForCustomer(customerId, selectedIds, limit - books.size()));
        }
        return books.stream().map(responseMapper::toBookCardResponse).toList();
    }

    /** Content-based: chấm điểm sách ứng viên theo thể loại, tác giả của sách khách đã mua, đã thích, đã đánh giá. */
    private List<BookStat> findContentBasedRecommendations(Long customerId, int limit) {
        Set<Long> ownedIds = customerBookRepository.findByCustomerId(customerId).stream()
                .map(CustomerBook::getBookId).collect(Collectors.toSet());
        Set<Long> favoriteIds = new HashSet<>(bookFavoriteRepository.findBookIdsByCustomerId(customerId));
        Map<Long, Integer> ratings = reviewRepository.findRatingsByCustomerId(customerId);
        if (ownedIds.isEmpty() && favoriteIds.isEmpty() && ratings.isEmpty()) return List.of();

        // Ứng viên: sách đã xuất bản mà khách chưa mua và chưa thích, mới nhất trước
        List<BookStat> candidates = bookRepository.findNewestRecommendationsForCustomer(
                customerId, Set.of(), RECOMMENDATION_CANDIDATE_POOL);
        Set<Long> bookIds = new HashSet<>(ownedIds);
        bookIds.addAll(favoriteIds);
        bookIds.addAll(ratings.keySet());
        candidates.forEach(book -> bookIds.add(book.getId()));

        return contentBasedScorer.recommend(ownedIds, favoriteIds, ratings, candidates,
                bookRepository.findFeaturesByIds(bookIds), limit);
    }

    // Gợi ý sách tương tự (cùng thể loại hoặc cùng tác giả) với sách đang xem
    @Override
    @Transactional(readOnly = true)
    public List<BookResponse> getSimilarBooks(Long bookId, int limit) {
        validateRecommendationLimit(limit);
        if (bookId == null || bookId <= 0) throw new BusinessException(BusinessError.VALIDATION_FAILED);
        bookRepository.findStatusById(bookId).filter(status -> status == BookStatus.PUBLISHED)
                .orElseThrow(() -> new BusinessException(BusinessError.BOOK_NOT_FOUND));
        return bookRepository.findSimilarRecommendations(bookId, limit).stream()
                .map(responseMapper::toBookCardResponse).toList();
    }

    // Kiểm tra tính hợp lệ của giới hạn số lượng sách gợi ý
    private void validateRecommendationLimit(int limit) {
        if (limit < 1 || limit > MAX_RECOMMENDATION_LIMIT) {
            throw new BusinessException(BusinessError.VALIDATION_FAILED);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<BookResponse> getCustomerBooks(String bookName, Long categoryId, Long authorId, int page, int size) {
        return responseMapper.toPageResponse(
                bookRepository.findAllWithStats(bookName, categoryId, authorId, BookStatus.PUBLISHED, page, size),
                responseMapper::toBookResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public CustomerBookOverviewResponse getCustomerBookOverview(Long bookId) {
        Book book = bookRepository.findBookWithMetadataById(bookId)
                .filter(candidate -> candidate.getStatus() == BookStatus.PUBLISHED)
                .orElseThrow(() -> new BusinessException(BusinessError.BOOK_NOT_FOUND));
        var chapters = chapterRepository.findPlaybackChaptersByBookId(bookId);
        return CustomerBookOverviewResponse.builder()
                .book(responseMapper.toBookResponse(book))
                .chapterCount(chapters.size())
                .totalDuration(chapters.stream().mapToLong(chapter -> chapter.duration() == null ? 0 : chapter.duration()).sum())
                .firstChapter(chapters.isEmpty() ? null : responseMapper.toCustomerChapter(chapters.getFirst()))
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CustomerChapterResponse> getCustomerChapters(Long bookId) {
        bookRepository.findStatusById(bookId)
                .filter(status -> status == BookStatus.PUBLISHED)
                .orElseThrow(() -> new BusinessException(BusinessError.BOOK_NOT_FOUND));
        // Trình nghe chỉ cần metadata, không tải văn bản và tài liệu biên tập của cả sách.
        return chapterRepository.findPlaybackChaptersByBookId(bookId).stream().map(responseMapper::toCustomerChapter).toList();
    }

    /** Admin: danh sách sách mọi trạng thái (lọc theo tên, thể loại, tác giả, trạng thái), có phân trang. */
    @Override
    public PageResponse<BookResponse> getBooks(String bookName, Long categoryId, Long authorId, BookStatus status,
                                               int page, int size) {
        return responseMapper.toPageResponse(
                bookRepository.findAllWithStats(bookName, categoryId, authorId, status, page, size),
                responseMapper::toBookResponse);
    }

    /** Admin: chi tiết sách kèm toàn bộ chương để biên tập. */
    @Override
    public BookResponse getBookById(Long bookId) {
        Book book = bookRepository.findById(bookId)
                .orElseThrow(() -> new BusinessException(BusinessError.BOOK_NOT_FOUND));
        // Chương là aggregate riêng: lấy qua ChapterRepository; ResponseMapper ký URL audio của từng chương
        book.setChapters(chapterRepository.findByBookId(bookId));
        return responseMapper.toBookResponse(book);
    }

    /**
     * Admin tạo sách mới từ file PDF và ảnh bìa đã upload vào tmp/. Sách được lưu ở trạng thái PROCESSING
     * rồi OCR chạy nền; kết quả (UNPUBLISHED / FAILED) được đẩy về trang admin qua SSE.
     * <p>
     * Verifies before saving and moves after: a failed save keeps the files in tmp/, a failed move rolls it back.
     */
    @Override
    @Transactional
    public BookResponse createBook(BookRequest req) {
        // 1. Kiểm tra file upload tồn tại, đúng loại (theo nội dung thật) và không quá dung lượng
        fileManagementService.verifyUpload(req.getContentFile(), UploadType.PDF);
        fileManagementService.verifyUpload(req.getCoverImage(), UploadType.IMAGE);

        // 2. Lưu sách với trạng thái PROCESSING: chưa có chương, chưa hiển thị cho khách
        Book book = new Book();
        applyRequest(book, req);
        book.setStatus(BookStatus.PROCESSING);
        Book saved = bookRepository.insert(book);
        // 3. Chuyển file từ tmp/ sang thư mục chính thức (đường dẫn đã ghi vào sách ở bước 2)
        fileManagementService.moveToPermanent(req.getContentFile(), UploadType.PDF);
        fileManagementService.moveToPermanent(req.getCoverImage(), UploadType.IMAGE);
        // 4. OCR mất nhiều thời gian: chạy ở thread riêng, và chỉ khi sách đã commit để thread đó thấy được sách
        transactionRunner.afterCommit(() -> backgroundJobRunner.submit(() -> processContent(saved)));
        return responseMapper.toBookResponse(saved);
    }

    /**
     * OCR -> lưu ảnh -> chia chương -> lưu chương và chuyển sách sang UNPUBLISHED -> báo cho trang admin.
     * Chạy trên thread nền nên không ném lỗi ra ngoài: mọi lỗi đều chuyển sách sang FAILED để admin upload lại.
     */
    private void processContent(Book book) {
        // Ảnh đã upload, để xoá đi nếu không lưu được chương; so khớp theo đúng block chứ không theo nội dung
        Map<OcrBlock.Image, String> imagePaths = new IdentityHashMap<>();
        try {
            // 1. Tải PDF từ storage và nhận dạng thành các block văn bản / ảnh / bảng
            List<OcrBlock> blocks = ocrService.recognize(storageService.load(book.getContentFile()));
            // 2. Upload ảnh trích từ PDF lên storage để tài liệu chương tham chiếu theo đường dẫn
            storeImages(book.getId(), blocks, imagePaths);
            // 3. Chia các block thành chương dựa trên heading đầu trang
            List<Chapter> chapters = ocrChapterMapper.toChapters(blocks, imagePaths);
            if (chapters.isEmpty()) {
                throw new IllegalStateException("No chapters extracted from document");
            }
            chapters.forEach(chapter -> chapter.setBookId(book.getId()));
            // 4. Lưu chương và đổi trạng thái sách trong cùng một giao dịch: không bao giờ có sách UNPUBLISHED thiếu chương
            transactionRunner.inTransaction(() -> {
                chapterRepository.saveAll(chapters);
                book.setStatus(BookStatus.UNPUBLISHED);
                bookRepository.updateStatus(book.getId(), book.getStatus());
            });
            log.info("Saved {} chapters for book {}", chapters.size(), book.getId());
        } catch (Exception e) {
            // Lỗi ở bất kỳ bước nào: dọn ảnh đã upload và đánh dấu sách FAILED
            log.error("Error processing document for book: {}", book.getId(), e);
            imagePaths.values().forEach(this::deleteOcrImage);
            book.setStatus(BookStatus.FAILED);
            bookRepository.updateStatus(book.getId(), book.getStatus());
        }
        // 5. Báo trạng thái mới cho các trang admin đang mở (SSE)
        adminEventPublisher.bookStatusChanged(book.getId(), book.getStatus());
    }

    /** Lưu các ảnh OCR lên storage, ghi đường dẫn vào {@code paths}; ảnh có định dạng không hỗ trợ bị bỏ qua. */
    private void storeImages(Long bookId, List<OcrBlock> blocks, Map<OcrBlock.Image, String> paths) {
        String folder = ChapterContentService.IMAGE_PATH_PREFIX + "books/" + bookId + "/";
        for (OcrBlock block : blocks) {
            if (!(block instanceof OcrBlock.Image image)) {
                continue;
            }
            String extension = OCR_IMAGE_EXTENSIONS.get(image.mimeType());
            if (extension == null) {
                log.warn("Skipping OCR image with unsupported mime type '{}'", image.mimeType());
                continue;
            }
            // Tên file ngẫu nhiên: images/books/{bookId}/{uuid}.{ext}
            String path = folder + UUID.randomUUID() + "." + extension;
            storageService.store(image.content(), path, image.mimeType());
            paths.put(image, path);
        }
    }

    /** Xóa ảnh OCR khi pipeline lỗi; lỗi xóa chỉ ghi log để không che mất lỗi gốc. */
    private void deleteOcrImage(String path) {
        try {
            storageService.delete(path);
        } catch (Exception e) {
            log.warn("Could not remove OCR image {}", path, e);
        }
    }

    /**
     * Admin cập nhật thông tin sách. Đổi file PDF sẽ xóa toàn bộ chương cũ và OCR lại từ đầu;
     * đổi ảnh bìa chỉ thay file. File cũ trên storage chỉ bị xóa sau khi giao dịch commit.
     */
    @Override
    @Transactional
    public BookResponse updateBook(Long bookId, BookRequest req) {
        Book book = bookRepository.findById(bookId)
                .orElseThrow(() -> new BusinessException(BusinessError.BOOK_NOT_FOUND));
        String oldCover = book.getCoverImage();
        String oldContent = book.getContentFile();

        boolean contentChanged = isNewFile(req.getContentFile(), oldContent);
        // OCR đang chạy sẽ lưu chương của file cũ đè lên lần OCR mới
        if (contentChanged && book.getStatus() == BookStatus.PROCESSING) {
            throw new BusinessException(BusinessError.BOOK_CONTENT_PROCESSING);
        }

        // Chỉ kiểm tra file thực sự mới; file giữ nguyên đã được kiểm tra từ lần lưu trước
        verifyIfNew(req.getContentFile(), oldContent, UploadType.PDF);
        verifyIfNew(req.getCoverImage(), oldCover, UploadType.IMAGE);
        applyRequest(book, req);

        // PDF mới: bỏ toàn bộ chương cũ (kèm audio, tiến độ nghe, hội thoại AI) rồi OCR lại từ đầu.
        // Sách quay về PROCESSING nên bị gỡ khỏi cửa hàng cho đến khi có chương và audio mới.
        List<String> replacedChapterFiles = List.of();
        if (contentChanged) {
            replacedChapterFiles = ChapterFiles.storedFilesOf(chapterRepository.findByBookId(bookId), chapterContentService);
            chapterRepository.deleteByBookId(bookId);
            book.setChapters(List.of());
            book.setStatus(BookStatus.PROCESSING);
        }

        bookRepository.update(book);
        moveIfNew(req.getContentFile(), oldContent, UploadType.PDF);
        moveIfNew(req.getCoverImage(), oldCover, UploadType.IMAGE);

        // File cũ chỉ xóa khi giao dịch đã commit: rollback thì sách vẫn trỏ tới file cũ nên phải còn file
        String newCover = book.getCoverImage();
        String newContent = book.getContentFile();
        List<String> filesToDelete = replacedChapterFiles;
        transactionRunner.afterCommit(() -> {
            deleteReplacedFile(oldCover, newCover, bookId);
            deleteReplacedFile(oldContent, newContent, bookId);
            if (contentChanged) {
                // Dọn audio/ảnh của chương cũ rồi chạy lại pipeline OCR với file PDF mới, trên thread nền
                backgroundJobRunner.submit(() -> {
                    filesToDelete.forEach(path -> deleteReplacedFile(path, null, bookId));
                    processContent(book);
                });
            }
        });
        return getBookById(bookId);
    }

    /**
     * Admin xóa hẳn sách cùng dữ liệu liên quan (chương, đánh giá, yêu thích, tiến độ nghe) và file trên storage.
     * Không cho xóa sách đang OCR hoặc đã phát sinh giao dịch.
     */
    @Override
    @Transactional
    public void deleteBook(Long bookId) {
        Book book = bookRepository.findById(bookId)
                .orElseThrow(() -> new BusinessException(BusinessError.BOOK_NOT_FOUND));
        // OCR đang chạy sẽ lưu chương vào sách đã bị xóa
        if (book.getStatus() == BookStatus.PROCESSING) {
            throw new BusinessException(BusinessError.BOOK_PROCESSING_CANNOT_DELETE);
        }
        // Xóa sách đã bán sẽ làm khách mất sách đã trả tiền và mất lịch sử doanh thu: chỉ cho ẩn sách
        if (customerBookRepository.existsByBookId(bookId) || paymentRepository.existsByBookId(bookId)) {
            throw new BusinessException(BusinessError.BOOK_HAS_TRANSACTIONS);
        }

        // Gom đường dẫn file trước khi xóa dữ liệu: audio + ảnh của các chương, file PDF và ảnh bìa
        List<String> files = new ArrayList<>(ChapterFiles.storedFilesOf(chapterRepository.findByBookId(bookId), chapterContentService));
        files.add(book.getContentFile());
        files.add(book.getCoverImage());

        // Mỗi repository chỉ xóa dữ liệu của mình; sách (kèm tác giả, thể loại) xóa sau cùng
        listenProgressRepository.deleteByBookId(bookId);
        bookFavoriteRepository.deleteByBookId(bookId);
        reviewRepository.deleteByBookId(bookId);
        chapterRepository.deleteByBookId(bookId);
        bookRepository.deleteById(bookId);

        // File trên storage không rollback được nên chỉ xóa khi DB đã commit
        transactionRunner.afterCommit(() -> files.forEach(path -> ChapterFiles.deleteQuietly(storageService, path)));
    }

    /**
     * Admin xuất bản sách cho khách hàng. Mọi chương phải có nội dung và audio,
     * nếu không khách sẽ gặp chương không nghe được.
     */
    @Override
    public void publishBook(Long bookId) {
        Book book = bookRepository.findById(bookId)
                .orElseThrow(() -> new BusinessException(BusinessError.BOOK_NOT_FOUND));
        chapterRepository.findByBookId(bookId).forEach(c -> {
            if (Objects.isNull(c.getAudioUrl()) || StringUtils.isBlank(c.getContent())) {
                throw new BusinessException(BusinessError.BOOK_ERROR_PUBLISH);
            }
        });
        book.setStatus(BookStatus.PUBLISHED);
        bookRepository.update(book);
    }

    /** Admin gỡ sách khỏi cửa hàng (ẩn với khách chưa mua); dữ liệu và quyền sở hữu của khách vẫn giữ nguyên. */
    @Override
    public void unpublishBook(Long bookId) {
        Book book = bookRepository.findById(bookId)
                .orElseThrow(() -> new BusinessException(BusinessError.BOOK_NOT_FOUND));
        book.setStatus(BookStatus.UNPUBLISHED);
        bookRepository.update(book);
    }

    /** Shared by create and update; the DTO is already validated and new files were verified. */
    private void applyRequest(Book book, BookRequest req) {
        book.setTitle(req.getTitle().trim());
        book.setPrice(req.getPrice());
        book.setDescription(req.getDescription());
        book.setVoice(Voice.builder().id(req.getVoiceId()).build());
        book.setCategories(req.getCategoryIds().stream()
                .map(id -> BookCategory.builder().category(Category.builder().id(id).build()).build())
                .toList());
        book.setAuthors(req.getAuthorIds().stream()
                .map(id -> BookAuthor.builder().author(Author.builder().id(id).build()).build())
                .toList());
        book.setContentFile(resolveFile(req.getContentFile(), book.getContentFile(), UploadType.PDF));
        book.setCoverImage(resolveFile(req.getCoverImage(), book.getCoverImage(), UploadType.IMAGE));
    }

    /** Đường dẫn lưu trong sách: file mới -> đường dẫn chính thức (bỏ tmp/), file cũ -> giữ nguyên. */
    private String resolveFile(String requested, String current, UploadType type) {
        return isNewFile(requested, current) ? type.permanentPath(requested) : current;
    }

    /** Frontend gửi lại đúng đường dẫn hiện tại khi không đổi file, đường dẫn tmp/ khi đã upload file mới. */
    private boolean isNewFile(String requested, String current) {
        return !requested.equals(current);
    }

    private void verifyIfNew(String requested, String current, UploadType type) {
        if (isNewFile(requested, current)) {
            fileManagementService.verifyUpload(requested, type);
        }
    }

    private void moveIfNew(String requested, String current, UploadType type) {
        if (isNewFile(requested, current)) {
            fileManagementService.moveToPermanent(requested, type);
        }
    }

    /** Every file has its own path, so a replaced file must be removed explicitly. */
    private void deleteReplacedFile(String oldPath, String newPath, Long bookId) {
        if (oldPath == null || oldPath.equals(newPath)) {
            return;
        }
        log.debug("Xóa file cũ {} của book {}", oldPath, bookId);
        ChapterFiles.deleteQuietly(storageService, oldPath);
    }

    /** Admin (dashboard): sách bán chạy trong kỳ (7/30/90/365 ngày gần nhất hoặc toàn bộ). */
    @Override
    @Transactional(readOnly = true)
    public PageResponse<BookResponse> getBestsellers(BestsellerPeriod period, int page, int size) {
        return responseMapper.toPageResponse(
                bookRepository.findBestsellers(period.endingAt(Instant.now()),
                        Math.max(page, 0), Math.clamp(size, 1, MAX_BESTSELLER_PAGE_SIZE)),
                responseMapper::toBookResponse);
    }
}
