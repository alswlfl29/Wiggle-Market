package com.ssafy.market.sale.domain;

import java.time.LocalDateTime;

public record ProductGalleryImageRecord(
    long fileId,
    String purpose,
    String mimeType,
    long byteSize,
    LocalDateTime createdAt,
    int displayOrder) {}
