package com.ssafy.market.message.dto.response;

public record ConversationFileRefResponse(
    String id,
    String purpose,
    String mimeType,
    long byteSize,
    String contentUrl,
    String createdAt) {}
