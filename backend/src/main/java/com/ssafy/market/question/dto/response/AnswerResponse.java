package com.ssafy.market.question.dto.response;

public record AnswerResponse(
    String id, String questionId, String body, String createdAt, String updatedAt) {}
