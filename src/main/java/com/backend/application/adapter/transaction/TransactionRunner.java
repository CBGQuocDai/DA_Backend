package com.backend.application.adapter.transaction;

/** Giao dịch nghiệp vụ, để tầng application không phụ thuộc cơ chế transaction của framework. */
public interface TransactionRunner {

    /** Chạy {@code action} trong một giao dịch riêng: lỗi thì rollback toàn bộ. */
    void inTransaction(Runnable action);

    /**
     * Chạy {@code action} sau khi giao dịch hiện tại commit; giao dịch rollback thì bỏ qua.
     * Không có giao dịch thì chạy ngay.
     */
    void afterCommit(Runnable action);
}
