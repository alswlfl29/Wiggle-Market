package com.ssafy.market.message.dto.response;

public record ConversationReservationResponse(
    String id,
    String postId,
    String scope,
    ConversationMemberResponse reservedMember,
    String status,
    String createdAt,
    String endedAt) {

  public static final String SCOPE_THIS_CONVERSATION = "THIS_CONVERSATION";
  public static final String SCOPE_OTHER = "OTHER";

  public static ConversationReservationResponse other(long postId, String status) {
    return new ConversationReservationResponse(
        null, String.valueOf(postId), SCOPE_OTHER, null, status, null, null);
  }
}
