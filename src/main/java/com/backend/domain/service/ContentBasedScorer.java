package com.backend.domain.service;

import com.backend.domain.model.BookStat;
import com.backend.domain.valueobject.BookFeature;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Gợi ý content-based theo thể loại và tác giả.
 * <ul>
 *   <li>Trọng số sách khách đã tương tác: w(i) = 2·[đã mua] + 1·[đã thích] + 0,5·(số sao − 3)</li>
 *   <li>Hồ sơ sở thích: U(c) = Σ w(i) với các sách i có thể loại c; U(a) tương tự cho tác giả</li>
 *   <li>Điểm sách ứng viên: score(b) = Σ U(c) / √|C(b)| + 1,5·Σ U(a)</li>
 * </ul>
 */
public final class ContentBasedScorer {

    private static final double OWNED_WEIGHT = 2.0;
    private static final double FAVORITE_WEIGHT = 1.0;
    private static final double RATING_WEIGHT = 0.5;
    private static final double NEUTRAL_RATING = 3.0;
    private static final double AUTHOR_FACTOR = 1.5;

    /** Trả về tối đa {@code limit} ứng viên có điểm > 0, điểm cao trước; bằng điểm giữ thứ tự ban đầu. */
    public List<BookStat> recommend(Set<Long> ownedIds, Set<Long> favoriteIds, Map<Long, Integer> ratings,
                                    List<BookStat> candidates, Map<Long, BookFeature> features, int limit) {
        // 1. Dựng hồ sơ sở thích từ sách đã mua, đã thích, đã đánh giá (đánh giá thấp làm giảm điểm)
        Map<Long, Double> categoryWeights = new HashMap<>();
        Map<Long, Double> authorWeights = new HashMap<>();
        Set<Long> interactedIds = new HashSet<>(ownedIds);
        interactedIds.addAll(favoriteIds);
        interactedIds.addAll(ratings.keySet());
        for (Long bookId : interactedIds) {
            BookFeature book = features.get(bookId);
            if (book == null) continue;
            Integer rating = ratings.get(bookId);
            double weight = (ownedIds.contains(bookId) ? OWNED_WEIGHT : 0)
                    + (favoriteIds.contains(bookId) ? FAVORITE_WEIGHT : 0)
                    + (rating != null ? RATING_WEIGHT * (rating - NEUTRAL_RATING) : 0);
            book.categoryIds().forEach(id -> categoryWeights.merge(id, weight, Double::sum));
            book.authorIds().forEach(id -> authorWeights.merge(id, weight, Double::sum));
        }

        // 2. Chấm điểm ứng viên và lấy những sách phù hợp nhất
        Map<Long, Double> scores = new HashMap<>();
        candidates.forEach(book -> scores.put(book.getId(),
                score(features.get(book.getId()), categoryWeights, authorWeights)));
        return candidates.stream()
                .filter(book -> scores.get(book.getId()) > 0)
                .sorted(Comparator.comparingDouble((BookStat book) -> scores.get(book.getId())).reversed())
                .limit(limit)
                .toList();
    }

    /** score(b) = Σ U(c) / √|C(b)| + 1,5·Σ U(a). */
    static double score(BookFeature book, Map<Long, Double> categoryWeights, Map<Long, Double> authorWeights) {
        if (book == null) return 0;
        double categoryScore = book.categoryIds().isEmpty() ? 0
                : book.categoryIds().stream().mapToDouble(id -> categoryWeights.getOrDefault(id, 0.0)).sum()
                  / Math.sqrt(book.categoryIds().size());
        double authorScore = book.authorIds().stream().mapToDouble(id -> authorWeights.getOrDefault(id, 0.0)).sum();
        return categoryScore + AUTHOR_FACTOR * authorScore;
    }
}
