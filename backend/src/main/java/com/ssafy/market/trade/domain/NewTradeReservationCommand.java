package com.ssafy.market.trade.domain;

import java.time.LocalDateTime;

public final class NewTradeReservationCommand {

  private Long id;
  private final long postId;
  private final long reservedMemberId;
  private final LocalDateTime createdAt;

  public NewTradeReservationCommand(long postId, long reservedMemberId, LocalDateTime createdAt) {
    this.postId = postId;
    this.reservedMemberId = reservedMemberId;
    this.createdAt = createdAt;
  }

  public Long getId() {
    return id;
  }

  public void setId(Long id) {
    this.id = id;
  }

  public long getPostId() {
    return postId;
  }

  public long getReservedMemberId() {
    return reservedMemberId;
  }

  public LocalDateTime getCreatedAt() {
    return createdAt;
  }
}
