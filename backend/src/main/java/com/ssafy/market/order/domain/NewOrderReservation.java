package com.ssafy.market.order.domain;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class NewOrderReservation {
  private Long id;
  private long buyerId;
  private long saleId;
  private int quantity;
  private String clientRequestId;
  private LocalDateTime createdAt;
  private LocalDateTime expiresAt;

  public NewOrderReservation(
      long buyerId,
      long saleId,
      int quantity,
      String clientRequestId,
      LocalDateTime createdAt,
      LocalDateTime expiresAt) {
    this.buyerId = buyerId;
    this.saleId = saleId;
    this.quantity = quantity;
    this.clientRequestId = clientRequestId;
    this.createdAt = createdAt;
    this.expiresAt = expiresAt;
  }
}
