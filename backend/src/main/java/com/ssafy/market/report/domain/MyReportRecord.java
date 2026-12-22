package com.ssafy.market.report.domain;

import java.time.LocalDateTime;

public record MyReportRecord(
    long id,
    Long tradePostId,
    String tradePostTitle,
    Long conversationId,
    String reasonCode,
    String body,
    LocalDateTime createdAt) {}
