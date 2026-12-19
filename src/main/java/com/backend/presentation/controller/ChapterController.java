package com.backend.presentation.controller;

import com.backend.domain.valueobject.BusinessError;
import com.backend.domain.exception.BusinessException;
import com.backend.application.dto.request.book.chapter.ChapterUploadAudioRequest;
import com.backend.application.service.ChapterService;
import com.backend.application.dto.request.book.chapter.ChapterCreateRequest;
import com.backend.application.dto.request.book.chapter.ChapterMergeRequest;
import com.backend.application.dto.request.book.chapter.ChapterGenerateAudioRequest;
import com.backend.application.dto.request.book.chapter.ChapterUpdateRequest;
import com.backend.presentation.dto.ApiResponse;
import com.backend.application.dto.response.chapter.ChapterResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/books/{bookId}/chapters")
public class ChapterController {

    private final ChapterService chapterService;

    /** Admin upload file audio có sẵn cho chương (thay cho gen bằng TTS). */
    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/{chapterId}/audio")
    public ResponseEntity<ApiResponse<Void>> uploadAudio(
        @PathVariable Long bookId, @PathVariable Long chapterId,
        @Validated @RequestBody ChapterUploadAudioRequest request) {
        chapterService.uploadAudio(bookId, chapterId, request);
        return ResponseEntity.ok(ApiResponse.<Void>builder().build());
    }

    /** Admin: danh sách chương của sách, kèm nội dung để biên tập. */
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping
    public ResponseEntity<ApiResponse<List<ChapterResponse>>> getChapters(
        @PathVariable Long bookId) {
        return ResponseEntity.ok(ApiResponse.<List<ChapterResponse>>builder()
            .data(chapterService.getChaptersByBookId(bookId))
            .build());
    }

    /** Admin thêm chương mới (chỉ có tiêu đề) tại vị trí chỉ định. */
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping
    public ResponseEntity<ApiResponse<ChapterResponse>> createChapter(
        @PathVariable Long bookId,
        @Validated @RequestBody ChapterCreateRequest req) {
        return ResponseEntity.ok(ApiResponse.<ChapterResponse>builder()
            .data(chapterService.createChapter(bookId, req))
            .build());
    }

    /** Admin yêu cầu gen audio cho chương bằng TTS; xử lý bất đồng bộ, kết quả báo qua SSE /admin/events. */
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/{chapterId}/audio")
    public ResponseEntity<ApiResponse<?>> generateAudio(
        @PathVariable Long bookId, @PathVariable Long chapterId,
        @Validated @RequestBody ChapterGenerateAudioRequest req) {
        // id trên đường dẫn và trong body phải khớp nhau
        if (!bookId.equals(req.getBookId()) || !chapterId.equals(req.getChapterId())) {
            throw new BusinessException(
                BusinessError.VALIDATION_FAILED);
        }
        chapterService.generateAudio(req);
        return ResponseEntity.ok(ApiResponse.builder().build());
    }

    /** Admin sửa nội dung, tiêu đề hoặc vị trí của chương (chỉ các trường được gửi lên). */
    @PreAuthorize("hasRole('ADMIN')")
    @PatchMapping("/{chapterId}")
    public ResponseEntity<ApiResponse<?>> update(
        @PathVariable Long bookId,
        @PathVariable Long chapterId,
        @Validated @RequestBody ChapterUpdateRequest req) {
        chapterService.update(bookId, chapterId, req);
        return ResponseEntity.ok(ApiResponse.builder().build());
    }

    /** Admin gộp các chương liền kề thành một (sửa chỗ OCR chia chương sai). */
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/merge")
    public ResponseEntity<ApiResponse<ChapterResponse>> mergeChapters(
        @PathVariable Long bookId,
        @Validated @RequestBody ChapterMergeRequest req) {
        return ResponseEntity.ok(ApiResponse.<ChapterResponse>builder()
            .data(chapterService.mergeChapters(bookId, req.getChapterIds()))
            .build());
    }

    /**
     * File PDF ảnh và bảng của chương, chỉ gọi khi người dùng bấm xem tệp đính kèm. Không khai báo
     * {@code produces} để lỗi nghiệp vụ vẫn trả về JSON như các endpoint khác.
     */
    @GetMapping("/{chapterId}/attachments")
    public ResponseEntity<byte[]> getAttachmentsPdf(
        @AuthenticationPrincipal Long userId,
        Authentication authentication,
        @PathVariable Long bookId,
        @PathVariable Long chapterId) {
        boolean isAdmin = authentication != null && authentication.getAuthorities().stream()
            .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
        byte[] pdf = chapterService.getAttachmentsPdf(userId, isAdmin, bookId, chapterId);
        return ResponseEntity.ok()
            .contentType(MediaType.APPLICATION_PDF)
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                .filename("tep-dinh-kem.pdf").build().toString())
            .body(pdf);
    }

    /** Nội dung tài liệu (JSON) của chương để người đọc xem */
    @GetMapping("/{chapterId}/content")
    public ResponseEntity<ApiResponse<String>> getChapterContent(
        @AuthenticationPrincipal Long userId,
        @PathVariable Long bookId,
        @PathVariable Long chapterId) {
        String content = chapterService.getChapterContent(userId, bookId, chapterId);
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(ApiResponse.<String>builder().data(content).build());
    }

    /** Admin xóa chương; các chương phía sau được dồn thứ tự lên. */
    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{chapterId}")
    public ResponseEntity<Void> deleteChapter(
        @PathVariable Long bookId, @PathVariable Long chapterId) {
        chapterService.deleteChapter(bookId, chapterId);
        return ResponseEntity.noContent().build();
    }

}
