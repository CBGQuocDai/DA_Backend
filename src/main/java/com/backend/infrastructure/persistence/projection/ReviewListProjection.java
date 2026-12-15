package com.backend.infrastructure.persistence.projection;

import java.time.Instant;

public interface ReviewListProjection {
    Long getId();
    Long getBookId();
    Long getCustomerId();
    String getCustomerName();
    String getCustomerAvatar();
    Integer getRate();
    String getContent();
    Instant getCreateAt();
}
