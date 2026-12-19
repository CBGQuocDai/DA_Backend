package com.backend.application.service.impl;

import com.backend.application.adapter.transaction.TransactionRunner;

import com.backend.application.adapter.cache.Cache;
import com.backend.domain.valueobject.*;
import com.backend.application.service.FileManagementService;
import com.backend.application.dto.request.book.chapter.ChapterUploadAudioRequest;
import com.backend.application.service.ChapterService;
import com.backend.application.adapter.content.ChapterAttachment;
import com.backend.application.adapter.content.ChapterContentService;
import com.backend.application.adapter.pdf.PdfDocument;
import com.backend.application.adapter.pdf.PdfService;
import com.backend.application.adapter.storage.StorageService;
import com.backend.application.adapter.messaging.MessageQueue;
import com.backend.application.adapter.realtime.AdminEventPublisher;
import com.backend.application.adapter.repository.BookRepository;
import com.backend.application.adapter.repository.ChapterRepository;
import com.backend.application.adapter.repository.CustomerBookRepository;
import com.backend.application.dto.response.chapter.ChapterResponse;
import com.backend.application.mapper.ResponseMapper;
import com.backend.application.dto.request.book.chapter.ChapterCreateRequest;
import com.backend.application.dto.request.book.chapter.ChapterGenerateAudioRequest;
import com.backend.application.dto.request.book.chapter.ChapterUpdateRequest;
import com.backend.application.adapter.messaging.GenerateAudioRequest;
import com.backend.application.dto.request.book.chapter.GenerateAudioResult;
import com.backend.domain.exception.BusinessException;
import com.backend.domain.model.Book;
import com.backend.domain.model.Chapter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.IntStream;


@Service
@RequiredArgsConstructor
@Slf4j
public class ChapterServiceImpl implements ChapterService {

    /** Mã job TTS đang chạy của từng chương; kết quả mang mã khác (job đã hủy hoặc đã bị thay) bị bỏ qua. */
    private static final String JOB_KEY_PREFIX = "job:chapter:";
    /** Đủ dài cho job xếp hàng lâu; hết hạn thì kết quả được nhận như job không có mã. */
    private static final Duration JOB_TTL = Duration.ofDays(1);

    private final ChapterRepository chapterRepository;
    private final BookRepository bookRepository;
    private final ResponseMapper responseMapper;
    private final MessageQueue messageQueue;
    private final ChapterContentService chapterContentService;
    private final CustomerBookRepository customerBookRepository;
    private final FileManagementService fileManagementService;
    private final AdminEventPublisher adminEventPublisher;
    private final PdfService pdfService;
    private final StorageService storageService;
    private final Cache cache;
    private final TransactionRunner transactionRunner;

    /** Admin: danh sách chương của sách (đủ nội dung biên tập) theo thứ tự. */
    @Override
    @Transactional(readOnly = true)
    public List<ChapterResponse> getChaptersByBookId(Long bookId) {
        return chapterRepository.findByBookId(bookId).stream().map(responseMapper::toChapterResponse).toList();
    }

    /**
     * Admin thêm chương trống (chỉ có tiêu đề) vào vị trí {@code chapterOrder}; các chương từ vị trí đó trở đi
     * lùi xuống một bậc. Vị trí vượt quá cuối sách được đưa về cuối.
     */
    @Override
    @Transactional
    public ChapterResponse createChapter(Long bookId, ChapterCreateRequest req) {
        // Khóa sách để các yêu cầu đổi thứ tự chương được xử lý lần lượt.
        bookRepository.findBookOverviewById(bookId)
                .orElseThrow(() -> new BusinessException(BusinessError.BOOK_NOT_FOUND));
        int last = chapterRepository.findMaxChapterOrder(bookId).orElse(0);
        int order = Math.min(req.getChapterOrder(), last + 1);
        if (order <= last) {
            chapterRepository.shiftOrders(bookId, order, last, 1);
        }
        Chapter chapter = Chapter.builder()
                .bookId(bookId)
                .title(req.getTitle().trim())
                .chapterOrder(order)
                .readingSpeed(1D)
                .build();
        return responseMapper.toChapterResponse(chapterRepository.save(chapter));
    }

    /**
     * Admin xóa một chương: dồn thứ tự các chương phía sau lên, hủy job TTS đang chạy (nếu có)
     * và xóa audio/ảnh của chương trên storage sau khi commit.
     */
    @Override
    @Transactional
    public void deleteChapter(Long bookId, Long chapterId) {
        // Khóa sách để việc dồn thứ tự chương được xử lý lần lượt
        bookRepository.findBookOverviewById(bookId)
                .orElseThrow(() -> new BusinessException(BusinessError.BOOK_NOT_FOUND));
        // Chương phải thuộc đúng sách trên đường dẫn, tránh xóa nhầm chương của sách khác
        Chapter chapter = chapterRepository.findById(chapterId)
                .filter(candidate -> Objects.equals(candidate.getBookId(), bookId))
                .orElseThrow(() -> new BusinessException(BusinessError.CHAPTER_NOT_FOUND));
        // Job TTS đang chạy sẽ upload audio cho chương không còn tồn tại: báo worker bỏ job
        String runningJob = chapter.getStatus() == ChapterStatus.PROCESSING_AUDIO
                ? cache.get(jobKey(chapterId)).orElse(null) : null;
        List<String> files = ChapterFiles.storedFilesOf(List.of(chapter), chapterContentService);

        chapterRepository.deleteById(chapterId);
        // Dồn các chương phía sau lên một bậc để thứ tự không bị hở
        int maxOrder = chapterRepository.findMaxChapterOrder(bookId).orElse(chapter.getChapterOrder());
        if (maxOrder > chapter.getChapterOrder()) {
            chapterRepository.shiftOrders(bookId, chapter.getChapterOrder() + 1, maxOrder, -1);
        }

        // Storage và hàng đợi không rollback được nên chỉ đụng tới khi DB đã commit
        transactionRunner.afterCommit(() -> {
            cache.delete(jobKey(chapterId));
            if (runningJob != null) {
                messageQueue.cancel(runningJob);
            }
            files.forEach(path -> ChapterFiles.deleteQuietly(storageService, path));
        });
        log.info("Deleted chapter {} of book {}", chapterId, bookId);
    }

    /**
     * Admin tự upload file audio cho chương (thay cho việc gen bằng TTS). File đã được upload vào tmp/
     * qua URL ký; ở đây chỉ kiểm tra, chuyển sang thư mục chính thức và đánh dấu chương AUDIO_READY.
     */
    @Override
    @Transactional
    public void uploadAudio(Long bookId, Long chapterId,
            ChapterUploadAudioRequest request) {
        Chapter chapter = chapterRepository.findById(chapterId).orElseThrow(
                () -> new BusinessException(BusinessError.CHAPTER_NOT_FOUND));
        if (!Objects.equals(chapter.getBookId(), bookId)) {
            throw new BusinessException(BusinessError.CHAPTER_NOT_FOUND);
        }
        // Đang gen audio bằng TTS: kết quả TTS về sau sẽ ghi đè audio admin vừa upload
        if (chapter.getStatus() == ChapterStatus.PROCESSING_AUDIO) {
            throw new BusinessException(BusinessError.CHAPTER_AUDIO_PROCESSING);
        }
        var type = UploadType.AUDIO;
        fileManagementService.verifyUpload(request.getAudioPath(), type);
        fileManagementService.moveToPermanent(request.getAudioPath(), type);
        chapter.setAudioUrl(type.permanentPath(request.getAudioPath()));
        chapter.setDuration(request.getDuration());
        chapter.setStatus(ChapterStatus.AUDIO_READY);
        chapterRepository.update(chapter);
    }

    /**
     * Admin yêu cầu gen audio cho chương bằng TTS: chuyển chương sang PROCESSING_AUDIO và gửi job lên
     * RabbitMQ cho tts-worker. Kết quả trả về bất đồng bộ qua {@link #handleAudioResult}.
     */
    @Override
    @Transactional
    public void generateAudio(ChapterGenerateAudioRequest req) {
        Book book = bookRepository.findById(req.getBookId()).orElseThrow(
                () -> new BusinessException(BusinessError.BOOK_NOT_FOUND)
        );
        Chapter chapter = chapterRepository.findById(req.getChapterId())
                .filter(candidate -> Objects.equals(candidate.getBookId(), req.getBookId())).orElseThrow(
                () -> new BusinessException(BusinessError.CHAPTER_NOT_FOUND)
        );
        // Văn bản TTS đọc: ảnh/bảng được thay bằng caption (chưa có thì câu trỏ tới tệp đính kèm), bỏ dấu ngắt trang
        String content = chapterContentService.text(chapter.getContent());
        if (content.isBlank()) {
            throw new BusinessException(BusinessError.CHAPTER_TEXT_EMPTY);
        }

        double readingSpeed = Objects.requireNonNullElse(req.getSpeed(), 1.0);
        // Mỗi chương chỉ có một job TTS tại một thời điểm
        if (chapter.getStatus() == ChapterStatus.PROCESSING_AUDIO) {
            throw new BusinessException(BusinessError.CHAPTER_AUDIO_PROCESSING);
        }

        String jobId = UUID.randomUUID().toString();
        chapter.setStatus(ChapterStatus.PROCESSING_AUDIO);
        chapter.setReadingSpeed(readingSpeed);
        chapterRepository.update(chapter);
        // Ghi trước khi gửi job để kết quả về sớm vẫn thấy mã; giao dịch rollback thì mã thừa vô hại vì chương không ở PROCESSING_AUDIO
        cache.put(jobKey(chapter.getId()), jobId, JOB_TTL);

        log.info("Queueing audio for book {} with voiceId {} and chapter {} at speed {}",
                book.getId(), book.getVoice() != null ? book.getVoice().getId() : null, chapter.getId(), readingSpeed);
        // Đọc cả tiêu đề chương trước nội dung; giọng mẫu lấy theo giọng đọc đã chọn cho sách
        String text = chapter.getTitle() + " - " + content;
        GenerateAudioRequest job = GenerateAudioRequest.builder()
                .chapterId(chapter.getId())
                .jobId(jobId)
                .exampleVoiceUrl(book.getVoice() != null ? book.getVoice().getExampleAudio() : "")
                .text(text)
                .speed(readingSpeed)
                .build();
        messageQueue.send(job);
    }

    /**
     * Admin sửa chương: chỉ cập nhật các trường được gửi lên (nội dung từ editor, tiêu đề, vị trí).
     * Đổi nội dung không xóa audio cũ; admin tự gen lại audio khi cần.
     */
    @Override
    @Transactional
    public void update(Long bookId, Long chapterId, ChapterUpdateRequest req) {
        // Đổi vị trí: khóa sách để các yêu cầu đổi thứ tự chương được xử lý lần lượt
        if (Objects.nonNull(req.getChapterOrder())) {
            bookRepository.findBookOverviewById(bookId)
                    .orElseThrow(() -> new BusinessException(BusinessError.BOOK_NOT_FOUND));
        }
        Chapter chapter = chapterRepository.findById(chapterId)
                .filter(candidate -> Objects.equals(candidate.getBookId(), bookId)).orElseThrow(
                () -> new BusinessException(BusinessError.CHAPTER_NOT_FOUND)
        );
        if (Objects.nonNull(req.getContent())) {
            // Kiểm tra tài liệu editor gửi lên và bỏ URL ký tạm của ảnh trước khi lưu
            chapter.setContent(chapterContentService.sanitize(req.getContent()));
        }
        if(Objects.nonNull(req.getTitle())) {
            chapter.setTitle(req.getTitle());
        }
        if (Objects.nonNull(req.getChapterOrder())) {
            moveChapter(bookId, chapter, req.getChapterOrder());
        }
        chapterRepository.update(chapter);
    }

    /**
     * Admin gộp các chương liền kề (thường để sửa chỗ OCR chia chương sai) vào chương đứng đầu.
     * Các chương còn lại bị xóa, thứ tự phía sau được dồn lên, audio cũ bị bỏ và job TTS đang chạy bị hủy.
     */
    @Override
    @Transactional
    public ChapterResponse mergeChapters(Long bookId, List<Long> chapterIds) {
        // Khóa sách để việc đổi thứ tự chương được xử lý lần lượt
        bookRepository.findBookOverviewById(bookId)
                .orElseThrow(() -> new BusinessException(BusinessError.BOOK_NOT_FOUND));
        LinkedHashSet<Long> ids = new LinkedHashSet<>(chapterIds);
        if (ids.size() < 2) {
            throw new BusinessException(BusinessError.VALIDATION_FAILED);
        }

        // Theo thứ tự chương, không theo thứ tự id gửi lên; thứ tự có thể có chỗ hở nên so theo vị trí
        List<Chapter> bookChapters = chapterRepository.findByBookId(bookId);
        List<Integer> positions = new ArrayList<>();
        for (int index = 0; index < bookChapters.size(); index++) {
            if (ids.contains(bookChapters.get(index).getId())) {
                positions.add(index);
            }
        }
        if (positions.size() != ids.size()) {
            throw new BusinessException(BusinessError.CHAPTER_NOT_FOUND);
        }
        // Các chương được chọn phải nằm liền nhau
        if (positions.getLast() - positions.getFirst() != positions.size() - 1) {
            throw new BusinessException(BusinessError.CHAPTER_MERGE_NOT_CONSECUTIVE);
        }

        // Đọc lại từng chương kèm khóa ghi để không chạy song song với việc tạo audio
        List<Chapter> merging = positions.stream()
                .map(index -> chapterRepository.findById(bookChapters.get(index).getId())
                        .orElseThrow(() -> new BusinessException(BusinessError.CHAPTER_NOT_FOUND)))
                .toList();
        // Job TTS của các chương bị gộp sẽ bị hủy sau commit
        List<String> cancelledJobs = merging.stream()
                .filter(chapter -> chapter.getStatus() == ChapterStatus.PROCESSING_AUDIO)
                .flatMap(chapter -> cache.get(jobKey(chapter.getId())).stream())
                .toList();
        // Giữ lại chương đầu tiên, nội dung là nội dung của tất cả chương nối theo thứ tự
        Chapter kept = merging.getFirst();
        kept.setContent(chapterContentService.merge(merging));
        // Nội dung đã đổi nên audio cũ không còn khớp
        kept.setAudioUrl(null);
        kept.setDuration(null);
        kept.setStatus(null);
        chapterRepository.update(kept);

        // Xóa các chương còn lại rồi dồn thứ tự các chương phía sau lên (số chương bị xóa) bậc
        Chapter last = merging.getLast();
        merging.subList(1, merging.size()).forEach(chapter -> chapterRepository.deleteById(chapter.getId()));
        int maxOrder = chapterRepository.findMaxChapterOrder(bookId).orElse(last.getChapterOrder());
        if (maxOrder > last.getChapterOrder()) {
            chapterRepository.shiftOrders(bookId, last.getChapterOrder() + 1, maxOrder, -(merging.size() - 1));
        }

        transactionRunner.afterCommit(() -> {
            merging.forEach(chapter -> cache.delete(jobKey(chapter.getId())));
            cancelledJobs.forEach(messageQueue::cancel);
        });
        log.info("Merged chapters {} of book {} into chapter {}", ids, bookId, kept.getId());
        return responseMapper.toChapterResponse(kept);
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] getAttachmentsPdf(Long userId, boolean isAdmin, Long bookId, Long chapterId) {
        List<PlaybackChapter> chapters = chapterRepository.findPlaybackChaptersByBookId(bookId);
        int index = IntStream.range(0, chapters.size())
                .filter(i -> chapters.get(i).id().equals(chapterId))
                .findFirst()
                .orElseThrow(() -> new BusinessException(BusinessError.CHAPTER_NOT_FOUND));
        // Admin xem mọi chương; người dùng xem được chương miễn phí, hoặc mọi chương khi đã mua sách
        if (!isAdmin && index >= Book.FREE_PREVIEW_CHAPTERS) {
            boolean published = bookRepository.findStatusById(bookId).filter(BookStatus.PUBLISHED::equals).isPresent();
            boolean owned = userId != null && customerBookRepository.existsByCustomerIdAndBookId(userId, bookId);
            if (!published || !owned) {
                throw new BusinessException(BusinessError.FORBIDDEN);
            }
        }
        String content = chapterRepository.findContentById(chapterId).orElse(null);
        List<ChapterAttachment> attachments = chapterContentService.attachments(content);
        if (attachments.isEmpty()) {
            throw new BusinessException(BusinessError.CHAPTER_ATTACHMENT_NOT_FOUND);
        }
        return attachmentsPdf(chapters.get(index).title(), attachments);
    }

    @Override
    @Transactional(readOnly = true)
    public String getChapterContent(Long userId, Long bookId, Long chapterId) {
        boolean published = bookRepository.findStatusById(bookId).filter(BookStatus.PUBLISHED::equals).isPresent();
        if (!published) {
            throw new BusinessException(BusinessError.BOOK_NOT_FOUND);
        }
        List<PlaybackChapter> chapters = chapterRepository.findPlaybackChaptersByBookId(bookId);
        int index = IntStream.range(0, chapters.size())
                .filter(i -> chapters.get(i).id().equals(chapterId))
                .findFirst()
                .orElseThrow(() -> new BusinessException(BusinessError.CHAPTER_NOT_FOUND));
        if (index >= Book.FREE_PREVIEW_CHAPTERS
                && (userId == null || !customerBookRepository.existsByCustomerIdAndBookId(userId, bookId))) {
            throw new BusinessException(BusinessError.FORBIDDEN);
        }
        String content = chapterRepository.findContentById(chapterId).orElse(null);
        return chapterContentService.forReading(content, responseMapper::signUrl);
    }

    /** Mỗi tệp đính kèm mang chú thích admin nhập trong editor, chưa có thì đánh số "Hình n", "Bảng n". */
    private byte[] attachmentsPdf(String chapterTitle, List<ChapterAttachment> attachments) {
        try (PdfDocument pdf = pdfService.create()) {
            pdf.title(chapterTitle);
            pdf.paragraph("Tệp đính kèm");
            int images = 0;
            int tables = 0;
            for (ChapterAttachment attachment : attachments) {
                String number = attachment instanceof ChapterAttachment.Image ? "Hình " + ++images : "Bảng " + ++tables;
                pdf.heading(attachment.caption().isBlank() ? number : attachment.caption());
                switch (attachment) {
                    case ChapterAttachment.Image image -> writeImage(pdf, image.path());
                    case ChapterAttachment.Table table -> pdf.table(table.rows(), table.headerRows());
                }
            }
            return pdf.toByteArray();
        } catch (UncheckedIOException e) {
            log.error("Could not render attachments PDF for chapter '{}'", chapterTitle, e);
            throw new BusinessException(BusinessError.ERROR_NOT_DEFINE);
        }
    }

    /** Ảnh lỗi (mất trên storage, định dạng không đọc được như WebP) chỉ để lại một dòng thông báo. */
    private void writeImage(PdfDocument pdf, String path) {
        try {
            pdf.image(storageService.load(path), path);
        } catch (Exception e) {
            log.warn("Could not add image {} to attachments PDF", path, e);
            pdf.paragraph("Không hiển thị được ảnh.");
        }
    }

    /** Dịch các chương nằm giữa vị trí cũ và mới để giữ thứ tự liên tục. */
    private void moveChapter(Long bookId, Chapter chapter, int requestedOrder) {
        int current = chapter.getChapterOrder();
        int target = Math.min(requestedOrder, chapterRepository.findMaxChapterOrder(bookId).orElse(current));
        if (target < current) {
            chapterRepository.shiftOrders(bookId, target, current - 1, 1);
        } else if (target > current) {
            chapterRepository.shiftOrders(bookId, current + 1, target, -1);
        }
        chapter.setChapterOrder(target);
    }

    /**
     * Nhận kết quả gen audio từ tts-worker (qua RabbitMQ). Bỏ qua kết quả của chương đã xóa, chương không còn
     * chờ audio, hoặc của job đã bị hủy/thay thế; còn lại cập nhật chương và báo trang admin qua SSE.
     */
    @Override
    @Transactional
    public void handleAudioResult(GenerateAudioResult result) {
        if (result.getChapterId() == null) {
            throw new IllegalArgumentException("TTS result is missing chapterId");
        }
        Chapter chapter = chapterRepository.findById(result.getChapterId()).orElse(null);
        if (chapter == null) {
            log.warn("TTS result for unknown chapter {}, ignoring", result.getChapterId());
            return;
        }
        if (chapter.getStatus() != ChapterStatus.PROCESSING_AUDIO) {
            log.warn("TTS result for chapter {} in status {}, ignoring", chapter.getId(), chapter.getStatus());
            return;
        }
        // Worker bản cũ không gửi jobId, hoặc mã trên Redis đã hết hạn: vẫn nhận kết quả, chỉ mất khả năng phát hiện job đã bị hủy
        String currentJobId = cache.get(jobKey(chapter.getId())).orElse(null);
        if (result.getJobId() != null && currentJobId != null && !result.getJobId().equals(currentJobId)) {
            // Job đã bị hủy (gộp chương) hoặc đã bị thay bằng một lần tạo audio mới
            log.warn("TTS result of job {} for chapter {} is stale, ignoring", result.getJobId(), chapter.getId());
            return;
        }
        if (result.isSuccess() && result.getAudioPath() != null && !result.getAudioPath().isBlank()) {
            chapter.setAudioUrl(result.getAudioPath());
            chapter.setDuration(result.getDuration());
            chapter.setStatus(ChapterStatus.AUDIO_READY);
        } else {
            log.error("TTS failed for chapter {}: {}", chapter.getId(), result.getError());
            chapter.setStatus(ChapterStatus.FAILED);
        }
        chapterRepository.update(chapter);
        // Sau khi commit: trang admin không đọc lại phải trạng thái cũ, và giao dịch rollback thì không có gì bị gửi đi
        transactionRunner.afterCommit(() -> {
            cache.delete(jobKey(chapter.getId()));
            adminEventPublisher.chapterStatusChanged(chapter.getBookId(), chapter.getId(),
                    chapter.getStatus(), chapter.getAudioUrl(), chapter.getDuration());
        });
    }

    private static String jobKey(Long chapterId) {
        return JOB_KEY_PREFIX + chapterId;
    }
}
