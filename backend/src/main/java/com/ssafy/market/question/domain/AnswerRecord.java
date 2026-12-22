package com.ssafy.market.question.domain;

import java.time.LocalDateTime;

public record AnswerRecord(
    long id,
    long questionId,
    long authorId,
    String body,
    LocalDateTime createdAt,
    LocalDateTime updatedAt,
    LocalDateTime deletedAt) {}
