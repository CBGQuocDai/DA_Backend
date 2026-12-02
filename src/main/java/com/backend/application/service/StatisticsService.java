package com.backend.application.service;

import com.backend.application.dto.response.statistics.PurchaseTrendResponse;
import com.backend.application.dto.response.statistics.StatisticsResponse;
import com.backend.domain.valueobject.BestsellerPeriod;

import java.time.ZoneOffset;

/** Dashboard figures that belong to no single aggregate; bestsellers are in BookService and CategoryService. */
public interface StatisticsService {

    /** Chuỗi tháng và "tháng này" tính theo giờ địa phương của client, tức UTC cộng {@code offset}. */
    StatisticsResponse getStatistics(int months, ZoneOffset offset);

    PurchaseTrendResponse getPurchaseTrend(BestsellerPeriod period);
}
