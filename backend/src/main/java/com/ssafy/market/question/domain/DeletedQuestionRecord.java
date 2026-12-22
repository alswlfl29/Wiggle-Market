package com.ssafy.market.question.domain;

import java.time.LocalDateTime;

public record DeletedQuestionRecord(
    long id, long authorId, LocalDateTime createdAt, LocalDateTime deletedAt) {}
