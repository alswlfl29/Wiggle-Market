package com.ssafy.market.question.domain;

import java.time.LocalDateTime;

public record QuestionLock(
    long id, long authorId, String title, String body, Long answerId, LocalDateTime deletedAt) {}
