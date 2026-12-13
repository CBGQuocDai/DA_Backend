package com.backend.application.service.impl;

import com.backend.application.adapter.content.ChapterAttachment;
import com.backend.application.adapter.content.ChapterContentService;
import com.backend.application.adapter.storage.StorageService;
import com.backend.domain.model.Chapter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.List;

/** File của chương trên storage (audio, ảnh OCR) cần dọn khi chương bị xóa hoặc thay thế. */
@Slf4j
final class ChapterFiles {

    private ChapterFiles() {
    }

    /** Audio và ảnh của các chương; chương có nội dung không đọc được thì chỉ lấy audio. */
    static List<String> storedFilesOf(List<Chapter> chapters, ChapterContentService chapterContentService) {
        List<String> paths = new ArrayList<>();
        for (Chapter chapter : chapters == null ? List.<Chapter>of() : chapters) {
            if (StringUtils.isNotBlank(chapter.getAudioUrl())) {
                paths.add(chapter.getAudioUrl());
            }
            try {
                chapterContentService.attachments(chapter.getContent()).stream()
                        .filter(ChapterAttachment.Image.class::isInstance)
                        .map(attachment -> ((ChapterAttachment.Image) attachment).path())
                        .forEach(paths::add);
            } catch (Exception ex) {
                log.warn("Không đọc được ảnh của chương {} để xóa: {}", chapter.getId(), ex.getMessage());
            }
        }
        return paths;
    }

    /** Xóa file, lỗi chỉ ghi log: file sót lại không làm hỏng dữ liệu, còn ném lỗi sau commit thì vô nghĩa. */
    static void deleteQuietly(StorageService storageService, String path) {
        if (StringUtils.isBlank(path)) {
            return;
        }
        try {
            storageService.delete(path);
        } catch (Exception ex) {
            log.warn("Không xóa được file {} trên storage: {}", path, ex.getMessage());
        }
    }
}
