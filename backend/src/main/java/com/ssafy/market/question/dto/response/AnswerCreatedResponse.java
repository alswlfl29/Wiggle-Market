package com.ssafy.market.question.dto.response;

public record AnswerCreatedResponse(
    String questionId, QuestionResponse.Answer currentAnswer, String answerStatus) {}
