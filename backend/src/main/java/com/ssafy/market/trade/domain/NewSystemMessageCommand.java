package com.ssafy.market.trade.domain;

import java.time.LocalDateTime;

public final class NewSystemMessageCommand {

  private Long id;
  private final long conversationId;
  private final long reservationId;
  private final String systemEvent;
  private final long sequenceNo;
  private final String body;
  private final LocalDateTime createdAt;

  public NewSystemMessageCommand(
      long conversationId,
      long reservationId,
      String systemEvent,
      long sequenceNo,
      String body,
      LocalDateTime createdAt) {
    this.conversationId = conversationId;
    this.reservationId = reservationId;
    this.systemEvent = systemEvent;
    this.sequenceNo = sequenceNo;
    this.body = body;
    this.createdAt = createdAt;
  }

  public Long getId() {
    return id;
  }

  public void setId(Long id) {
    this.id = id;
  }

  public long getConversationId() {
    return conversationId;
  }

  public long getReservationId() {
    return reservationId;
  }

  public String getSystemEvent() {
    return systemEvent;
  }

  public long getSequenceNo() {
    return sequenceNo;
  }

  public String getBody() {
    return body;
  }

  public LocalDateTime getCreatedAt() {
    return createdAt;
  }
}
