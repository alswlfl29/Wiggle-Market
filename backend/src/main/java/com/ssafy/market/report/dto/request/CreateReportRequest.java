package com.ssafy.market.report.dto.request;

public record CreateReportRequest(
    String tradePostId, String conversationId, String reasonCode, String body) {}
