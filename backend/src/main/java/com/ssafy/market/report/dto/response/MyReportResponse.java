package com.ssafy.market.report.dto.response;

public record MyReportResponse(
    String id,
    ReportTargetResponse target,
    String conversationId,
    String reasonCode,
    String body,
    String createdAt) {}
