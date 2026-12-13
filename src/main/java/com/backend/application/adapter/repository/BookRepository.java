package com.backend.application.adapter.repository;

import com.backend.application.dto.response.PageResponse;
import com.backend.domain.model.Book;
import com.backend.domain.model.BookStat;
import com.backend.domain.valueobject.BestsellerPeriod;
import com.backend.domain.valueobject.BookFeature;
import com.backend.domain.valueobject.BookStatus;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public interface BookRepository {
    // Đọc trạng thái xuất bản của sách nhanh theo ID mà không cần nạp toàn bộ entity nặng
    Optional<BookStatus> findStatusById(Long id);

    /** Lấy thông tin sách, giọng đọc, tác giả và thể loại, không nạp nội dung chương. */
    Optional<Book> findBookWithMetadataById(Long id);

    /** Tạo sách mới và lưu các liên kết tác giả, thể loại. */
    Book insert(Book book);

    /** Lấy sách theo ID kèm giọng đọc, tác giả, thể loại và chương; trả về rỗng nếu không tồn tại. */
    Optional<Book> findById(Long id);

    /** Chỉ lấy dữ liệu bảng sách, không join các entity liên quan; giữ khóa ghi đến hết giao dịch. */
    Optional<Book> findBookOverviewById(Long id);

    /** Lọc và phân trang sách theo tên, thể loại, tác giả, trạng thái, kèm điểm đánh giá. */
    PageResponse<BookStat> findAllWithStats(String bookName, Long categoryId, Long authorId,
                                            BookStatus status, int page, int size);

    /** Cập nhật dữ liệu của sách hiện có. */
    void update(Book book);

    /** Chỉ đổi trạng thái sách, không ghi đè các trường khác có thể vừa được sửa ở nơi khác. */
    void updateStatus(Long id, BookStatus status);

    /** Xóa sách theo ID. */
    void deleteById(Long id);

    /** Có cuốn sách nào đang dùng giọng đọc này không. */
    boolean existsByVoiceId(Long voiceId);

    /** Có cuốn sách nào đang gán tác giả này không. */
    boolean existsByAuthorId(Long authorId);

    /** Có cuốn sách nào đang gán thể loại này không. */
    boolean existsByCategoryId(Long categoryId);

    /** Lấy danh sách sách theo các ID được chỉ định. */
    List<Book> findAllById(List<Long> bookIds);

    /** Lấy một trang thống kê lượt mua trong kỳ và kỳ trước, sắp xếp lượt mua giảm dần; chỉ gồm sách có lượt mua trong kỳ. */
    PageResponse<BookStat> findBestsellers(BestsellerPeriod.Window window, int page, int size);

    /** Gợi ý sách mới nhất  */
    List<BookStat> findNewestRecommendations(int limit);

    /** Lấy đặc trưng nội dung (ID thể loại, ID tác giả) của các sách, phục vụ gợi ý content-based. */
    Map<Long, BookFeature> findFeaturesByIds(Collection<Long> bookIds);

    /** tìm sách mới nhất loại trừ sách đã mua, đã thích và sách đã chọn trước đó. */
    List<BookStat> findNewestRecommendationsForCustomer(Long customerId, Set<Long> selectedBookIds, int limit);

    /** Gợi ý sách tương tự (cùng thể loại hoặc cùng tác giả), loại trừ chính cuốn sách đang xem. */
    List<BookStat> findSimilarRecommendations(Long bookId, int limit);
}
