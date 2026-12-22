package com.ssafy.market.question.dto.request;

import jakarta.validation.constraints.NotBlank;

public record QuestionWriteRequest(@NotBlank String title, @NotBlank String body) {}
