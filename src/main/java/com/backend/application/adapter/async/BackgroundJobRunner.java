package com.backend.application.adapter.async;

/** Chạy việc tốn thời gian (OCR sách) ở luồng nền, không giữ request của admin. */
public interface BackgroundJobRunner {

    /** Xếp {@code job} vào hàng đợi chạy nền; trả về ngay. */
    void submit(Runnable job);
}
