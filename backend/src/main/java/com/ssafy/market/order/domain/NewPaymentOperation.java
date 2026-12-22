package com.ssafy.market.order.domain;

import java.time.LocalDateTime;

public final class NewPaymentOperation {

  private Long id;
  private final long orderId;
  private final String kind;
  private final String origin;
  private final String requestId;
  private final String idempotencyKey;
  private final String status;
  private final int attemptCount;
  private final LocalDateTime nextCheckAt;
  private final LocalDateTime leaseUntil;
  private final LocalDateTime createdAt;

  public NewPaymentOperation(
      long orderId,
      String kind,
      String origin,
      String requestId,
      String idempotencyKey,
      String status,
      int attemptCount,
      LocalDateTime nextCheckAt,
      LocalDateTime createdAt) {
    this(
        orderId,
        kind,
        origin,
        requestId,
        idempotencyKey,
        status,
        attemptCount,
        nextCheckAt,
        null,
        createdAt);
  }

  public NewPaymentOperation(
      long orderId,
      String kind,
      String origin,
      String requestId,
      String idempotencyKey,
      String status,
      int attemptCount,
      LocalDateTime nextCheckAt,
      LocalDateTime leaseUntil,
      LocalDateTime createdAt) {
    this.orderId = orderId;
    this.kind = kind;
    this.origin = origin;
    this.requestId = requestId;
    this.idempotencyKey = idempotencyKey;
    this.status = status;
    this.attemptCount = attemptCount;
    this.nextCheckAt = nextCheckAt;
    this.leaseUntil = leaseUntil;
    this.createdAt = createdAt;
  }

  public Long getId() {
    return id;
  }

  public void setId(Long id) {
    this.id = id;
  }

  public long getOrderId() {
    return orderId;
  }

  public String getKind() {
    return kind;
  }

  public String getOrigin() {
    return origin;
  }

  public String getRequestId() {
    return requestId;
  }

  public String getIdempotencyKey() {
    return idempotencyKey;
  }

  public String getStatus() {
    return status;
  }

  public int getAttemptCount() {
    return attemptCount;
  }

  public LocalDateTime getNextCheckAt() {
    return nextCheckAt;
  }

  public LocalDateTime getLeaseUntil() {
    return leaseUntil;
  }

  public LocalDateTime getCreatedAt() {
    return createdAt;
  }
}
