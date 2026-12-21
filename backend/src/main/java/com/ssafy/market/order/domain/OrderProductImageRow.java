package com.ssafy.market.order.domain;

import java.time.LocalDateTime;

public record OrderProductImageRow(
    long fileId, String purpose, String mimeType, long byteSize, LocalDateTime createdAt) {}
