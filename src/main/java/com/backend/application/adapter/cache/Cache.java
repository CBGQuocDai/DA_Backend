package com.backend.application.adapter.cache;

import java.time.Duration;
import java.util.Optional;

/** Kho key-value có hạn dùng; người gọi tự đặt tiền tố key (vd. {@code job:}) để không đụng dữ liệu khác. */
public interface Cache {
    void put(String key, String value, Duration ttl);

    Optional<String> get(String key);

    boolean exists(String key);

    void delete(String key);
}
