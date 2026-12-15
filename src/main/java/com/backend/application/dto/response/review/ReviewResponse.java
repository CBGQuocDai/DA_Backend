package com.backend.application.dto.response.review;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReviewResponse {

    private Long id;
    private Long bookId;
    private Integer rate;
    private String content;
    private Instant createAt;
    private Long customerId;
    private String customerName;
    private String customerAvatar;
}
