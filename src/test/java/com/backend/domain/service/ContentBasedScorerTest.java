package com.backend.domain.service;

import com.backend.domain.model.BookStat;
import com.backend.domain.valueobject.BookFeature;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ContentBasedScorerTest {

    /**
     * Khách mua sách 100 (thể loại 1, 2; tác giả 10) và thích sách 101 (thể loại 1; tác giả 11)
     * => U(1) = 3, U(2) = 2, U(10) = 2, U(11) = 1.
     */
    @Test
    void recommend_ordersCandidatesByContentScore() {
        Map<Long, BookFeature> features = Map.of(
                100L, new BookFeature(100L, Set.of(1L, 2L), Set.of(10L)),
                101L, new BookFeature(101L, Set.of(1L), Set.of(11L)),
                1L, new BookFeature(1L, Set.of(2L), Set.of(11L)),             // 2 + 1,5·1   = 3,5
                2L, new BookFeature(2L, Set.of(1L), Set.of(12L)),             // 3           = 3,0
                3L, new BookFeature(3L, Set.of(3L), Set.of(10L)),             // 1,5·2       = 3,0
                4L, new BookFeature(4L, Set.of(1L, 2L, 3L, 4L), Set.of(12L)), // (3+2)/√4    = 2,5
                5L, new BookFeature(5L, Set.of(5L), Set.of(13L)));            // 0 -> bị loại
        List<BookStat> candidates = List.of(book(5L), book(4L), book(3L), book(2L), book(1L));

        var result = new ContentBasedScorer().recommend(Set.of(100L), Set.of(101L), Map.of(),
                candidates, features, 10);

        // 3 và 2 bằng điểm => giữ thứ tự ứng viên ban đầu (3 mới hơn)
        assertThat(result).extracting(BookStat::getId).containsExactly(1L, 3L, 2L, 4L);
    }

    /** Khách chỉ đánh giá 1 sao sách 100 (không mua, không thích) => sách cùng thể loại bị loại. */
    @Test
    void recommend_excludesBooksSimilarToLowRatedOnes() {
        Map<Long, BookFeature> features = Map.of(
                100L, new BookFeature(100L, Set.of(3L), Set.of(10L)),
                1L, new BookFeature(1L, Set.of(3L), Set.of(12L)));     // 0,5·(1 − 3) = −1

        var result = new ContentBasedScorer().recommend(Set.of(), Set.of(), Map.of(100L, 1.0),
                List.of(book(1L)), features, 10);

        assertThat(result).isEmpty();
    }

    private static BookStat book(Long id) {
        return BookStat.builder().id(id).build();
    }
}
