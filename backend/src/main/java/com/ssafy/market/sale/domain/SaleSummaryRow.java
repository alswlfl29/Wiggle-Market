package com.ssafy.market.sale.domain;

import java.time.LocalDateTime;

public record SaleSummaryRow(
    long id,
    long productId,
    String title,
    long categoryId,
    long sellerId,
    String sellerDisplayName,
    String sellerIntroduction,
    String sellerCustomerPhone,
    String sellerStoreUrl,
    Long imageId,
    String imagePurpose,
    String imageMimeType,
    Long imageByteSize,
    LocalDateTime imageCreatedAt,
    long unitPrice,
    long deliveryFee,
    LocalDateTime startsAt,
    LocalDateTime endsAt,
    int supplyQuantity,
    int heldQuantity,
    int soldQuantity,
    boolean restricted) {

  public int remainingQuantity() {
    return Math.max(0, supplyQuantity - heldQuantity - soldQuantity);
  }
}
