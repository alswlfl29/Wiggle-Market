package com.ssafy.market.sale.domain;

public record MemberSaleUsageRecord(int heldQuantity, int paidQuantity) {
  public int totalUsed() {
    return heldQuantity + paidQuantity;
  }
}
