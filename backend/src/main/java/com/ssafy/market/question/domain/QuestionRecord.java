package com.ssafy.market.question.domain;

import java.time.LocalDateTime;

public record QuestionRecord(
    long id,
    long saleId,
    long authorId,
    String nickname,
    String title,
    String body,
    Long answerId,
    String answerBody,
    LocalDateTime answerCreatedAt,
    LocalDateTime answerUpdatedAt,
    LocalDateTime createdAt,
    LocalDateTime updatedAt) {}
