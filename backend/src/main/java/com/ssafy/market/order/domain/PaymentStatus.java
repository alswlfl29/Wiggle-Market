package com.ssafy.market.order.domain;

public enum PaymentStatus {
  READY,
  APPROVING,
  APPROVAL_UNKNOWN,
  SUCCEEDED,
  CANCELLING,
  CANCEL_UNKNOWN,
  FAILED,
  CANCELLED
}
