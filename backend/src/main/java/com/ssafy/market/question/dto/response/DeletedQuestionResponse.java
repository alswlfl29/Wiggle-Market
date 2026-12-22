package com.ssafy.market.question.dto.response;

public record DeletedQuestionResponse(
    String id, String authorId, String createdAt, String deletedAt) {}
