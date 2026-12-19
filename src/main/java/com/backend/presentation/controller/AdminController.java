package com.backend.presentation.controller;

import com.backend.presentation.sse.SseAdminEventPublisher;
import com.backend.application.dto.request.user.LoginRequest;
import com.backend.application.dto.response.statistics.PurchaseTrendResponse;
import com.backend.application.dto.response.statistics.StatisticsResponse;
import com.backend.application.dto.response.user.LoginResponse;
import com.backend.application.service.AdminService;
import com.backend.application.service.StatisticsService;
import com.backend.domain.valueobject.BestsellerPeriod;
import com.backend.presentation.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * API dành cho trang quản trị: đăng nhập admin, thống kê dashboard và kênh SSE nhận trạng thái
 * xử lý nền (OCR sách, gen audio chương).
 */
@RestController
@RequestMapping("/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;
    private final StatisticsService statisticsService;
    private final SseAdminEventPublisher adminEventStream;

//    endpoint đăng nhập admin bằng email/mật khẩu, trả về access token (JWT)
    @PostMapping("/login")
    public ResponseEntity<ApiResponse<LoginResponse>> login(@Validated @RequestBody LoginRequest loginRequest) {
        LoginResponse data = adminService.login(loginRequest);
        return ResponseEntity.ok(ApiResponse.<LoginResponse>builder()
                .data(data)
                .build());
    }

//    endpoint thống kê doanh thu
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/statistics")
    public ResponseEntity<ApiResponse<StatisticsResponse>> getStatistics(
            @RequestParam(defaultValue = "12") int months,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime at) {
        // Chỉ dùng múi giờ của client để chia tháng; thời điểm hiện tại lấy theo đồng hồ server
        ZoneOffset offset = at != null ? at.getOffset() : ZoneOffset.UTC;
        return ResponseEntity.ok(ApiResponse.<StatisticsResponse>builder()
                .data(statisticsService.getStatistics(months, offset))
                .build());
    }

//    endpoint tổng lượt mua trong kỳ, so với kỳ liền trước
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/statistics/purchases")
    public ResponseEntity<ApiResponse<PurchaseTrendResponse>> getPurchaseTrend(
            @RequestParam(defaultValue = "MONTH") BestsellerPeriod period) {
        return ResponseEntity.ok(ApiResponse.<PurchaseTrendResponse>builder()
                .data(statisticsService.getPurchaseTrend(period))
                .build());
    }

//    endpoint SSE: đẩy trạng thái OCR của sách và trạng thái gen audio của chương tới trang admin
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping(value = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> events() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noCache())
                // Tắt buffering của nginx để event tới trình duyệt ngay
                .header("X-Accel-Buffering", "no")
                .body(adminEventStream.subscribe());
    }
}
