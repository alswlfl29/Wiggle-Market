package com.ssafy.market.question.dto.request;

import jakarta.validation.constraints.NotBlank;

public record AnswerWriteRequest(@NotBlank String body) {}
