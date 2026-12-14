package com.backend.domain.valueobject;

import lombok.Getter;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Getter
public enum UploadType {
    // Ảnh hiển thị thẳng trên web (bìa, avatar) nên giữ nhẹ
    IMAGE("images/", 2L * 1024L * 1024L,
            Map.of("jpg", List.of("image/jpeg", "image/png", "image/webp"),
                    "jpeg", List.of("image/jpeg", "image/png", "image/webp"),
                    "png", List.of("image/png", "image/jpeg", "image/webp"),
                    "webp", List.of("image/webp", "image/jpeg", "image/png")),
            BusinessError.IMAGE_FORMAT_INCORRECT, BusinessError.IMAGE_TOO_LARGE),
    // Đủ cho một chương khoảng 20 phút kể cả file WAV
    AUDIO("audio/", 100L * 1024L * 1024L, AudioFormats.CONTENT_TYPES,
            BusinessError.AUDIO_FORMAT_INCORRECT, BusinessError.AUDIO_TOO_LARGE),
    // Reference clip for voice cloning: OmniVoice works best with a few seconds of speech
    VOICE_SAMPLE("voices/", 5L * 1024L * 1024L, AudioFormats.CONTENT_TYPES,
            BusinessError.AUDIO_FORMAT_INCORRECT, BusinessError.VOICE_SAMPLE_TOO_LARGE),
    PDF("pdfs/", 100L * 1024L * 1024L,
            Map.of("pdf", List.of("application/pdf")),
            BusinessError.PDF_FORMAT_INCORRECT, BusinessError.PDF_TOO_LARGE);

    // Files wait here until a book/voice claims them; a bucket lifecycle rule removes the abandoned ones
    public static final String TEMP_PREFIX = "tmp/";

    private final String pathPrefix;
    private final long maxSize;
    // The first content type of an extension is the one its uploads are signed with
    private final Map<String, List<String>> contentTypesByExtension;
    private final BusinessError formatError;
    private final BusinessError sizeError;

    UploadType(String pathPrefix, long maxSize, Map<String, List<String>> contentTypesByExtension,
               BusinessError formatError, BusinessError sizeError) {
        this.pathPrefix = pathPrefix;
        this.maxSize = maxSize;
        this.contentTypesByExtension = contentTypesByExtension;
        this.formatError = formatError;
        this.sizeError = sizeError;
    }

    public String newPath(String extension) {
        return pathPrefix + UUID.randomUUID() + "." + extension;
    }

    public String permanentPath(String tempPath) {
        return tempPath.substring(TEMP_PREFIX.length());
    }

    // A holder class, since enum constants cannot read the enum's own static fields
    private static final class AudioFormats {
        static final Map<String, List<String>> CONTENT_TYPES = Map.of(
                "mp3", List.of("audio/mpeg", "audio/mp3"),
                "wav", List.of("audio/wav", "audio/x-wav", "audio/wave", "audio/vnd.wave"));
    }
}
