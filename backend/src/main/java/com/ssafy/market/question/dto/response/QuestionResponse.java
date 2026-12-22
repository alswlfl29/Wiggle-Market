package com.ssafy.market.question.dto.response;

public record QuestionResponse(
    String id,
    String saleId,
    Author author,
    String title,
    String body,
    String answerStatus,
    Answer currentAnswer,
    String createdAt,
    String updatedAt,
    boolean canEdit,
    boolean canDelete) {
  public record Author(String id, String nickname) {}

  public record Answer(String id, String body, String createdAt, String updatedAt) {}
}
