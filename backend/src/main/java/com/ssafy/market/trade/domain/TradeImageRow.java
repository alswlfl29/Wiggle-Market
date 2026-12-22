package com.ssafy.market.trade.domain;

import java.time.LocalDateTime;

public record TradeImageRow(
    long fileId,
    String purpose,
    String mimeType,
    long byteSize,
    LocalDateTime createdAt,
    int displayOrder) {}
