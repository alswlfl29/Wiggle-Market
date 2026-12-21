package com.ssafy.market.message.dto.response;

public record ConversationPostResponse(
    String id,
    String title,
    String tradeType,
    long price,
    String status,
    boolean deleted,
    ConversationFileRefResponse representativeImage) {}
