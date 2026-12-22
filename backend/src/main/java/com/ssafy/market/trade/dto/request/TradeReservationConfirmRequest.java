package com.ssafy.market.trade.dto.request;

import tools.jackson.databind.JsonNode;

/**
 * TRADE-08 대화 상대 거래 확정 요청 DTO.
 *
 * <p>{@code conversation_id}와 {@code expected_latest_reservation_id} 두 키의 명시적 전송 여부를 검증하기 위해 {@code
 * *Present} 플래그를 기록한다.
 */
public class TradeReservationConfirmRequest {

  private JsonNode conversationId;
  private boolean conversationIdPresent;

  private JsonNode expectedLatestReservationId;
  private boolean expectedLatestReservationIdPresent;

  public TradeReservationConfirmRequest() {}

  public JsonNode getConversationId() {
    return conversationId;
  }

  public boolean isConversationIdPresent() {
    return conversationIdPresent;
  }

  public void setConversationId(JsonNode conversationId) {
    this.conversationId = conversationId;
    this.conversationIdPresent = true;
  }

  public JsonNode getExpectedLatestReservationId() {
    return expectedLatestReservationId;
  }

  public boolean isExpectedLatestReservationIdPresent() {
    return expectedLatestReservationIdPresent;
  }

  public void setExpectedLatestReservationId(JsonNode expectedLatestReservationId) {
    this.expectedLatestReservationId = expectedLatestReservationId;
    this.expectedLatestReservationIdPresent = true;
  }
}
