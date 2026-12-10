package com.backend.domain.valueobject;

import java.util.Set;

/**
 * Đặc trưng nội dung của một cuốn sách dùng cho gợi ý content-based:
 * tập ID thể loại và tập ID tác giả (tương đương vector nhị phân 0/1).
 */
public record BookFeature(Long bookId, Set<Long> categoryIds, Set<Long> authorIds) {

    public BookFeature {
        categoryIds = categoryIds == null ? Set.of() : Set.copyOf(categoryIds);
        authorIds = authorIds == null ? Set.of() : Set.copyOf(authorIds);
    }
}
