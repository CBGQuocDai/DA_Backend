package com.backend.infrastructure.persistence.repository;

import com.backend.domain.valueobject.PaymentStatus;
import com.backend.infrastructure.persistence.entity.JpaPaymentEntity;
import com.backend.infrastructure.persistence.projection.MonthlyTotalProjection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface JpaPaymentRepository extends JpaRepository<JpaPaymentEntity, Long> {

    Optional<JpaPaymentEntity> findByPaymentCode(String paymentCode);

    Optional<JpaPaymentEntity> findFirstByCustomerIdAndBookIdAndStatusOrderByCreatedAtDesc(Long customerId, Long bookId, PaymentStatus status);

    /**
     * Nhóm thanh toán thành công theo tháng. paid_at lưu theo UTC; cộng thêm {@code offsetSeconds}
     * (vd. 25200 cho UTC+7) để ra giờ địa phương của client rồi mới lấy năm và tháng.
     */
    @Query(value = """
            SELECT t.yr AS yr, t.mo AS mo, COUNT(*) AS total, SUM(t.amount) AS amount
            FROM (SELECT CAST(EXTRACT(YEAR FROM t0.local_at) AS INTEGER) AS yr,
                         CAST(EXTRACT(MONTH FROM t0.local_at) AS INTEGER) AS mo,
                         t0.amount AS amount
                  FROM (SELECT (p.paid_at AT TIME ZONE 'UTC') + make_interval(secs => :offsetSeconds) AS local_at,
                               p.amount AS amount
                        FROM tbl_payment p
                        WHERE p.status = 'PAID' AND p.paid_at >= :from) t0) t
            GROUP BY t.yr, t.mo
            """, nativeQuery = true)
    List<MonthlyTotalProjection> sumPaidByMonth(@Param("from") Instant from, @Param("offsetSeconds") int offsetSeconds);

    boolean existsByBookId(Long bookId);
}
