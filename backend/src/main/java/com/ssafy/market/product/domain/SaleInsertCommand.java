package com.ssafy.market.product.domain;

import java.time.LocalDateTime;

public class SaleInsertCommand {

  private Long id;
  private final long sellerId;
  private final long productId;
  private final String title;
  private final long categoryId;
  private final long unitPrice;
  private final int supplyQuantity;
  private final int perMemberLimit;
  private final LocalDateTime startsAt;
  private final LocalDateTime endsAt;
  private final long deliveryFee;
  private final String dispatchNotice;

  public SaleInsertCommand(
      long sellerId,
      long productId,
      String title,
      long categoryId,
      long unitPrice,
      int supplyQuantity,
      int perMemberLimit,
      LocalDateTime startsAt,
      LocalDateTime endsAt,
      long deliveryFee,
      String dispatchNotice) {
    this.sellerId = sellerId;
    this.productId = productId;
    this.title = title;
    this.categoryId = categoryId;
    this.unitPrice = unitPrice;
    this.supplyQuantity = supplyQuantity;
    this.perMemberLimit = perMemberLimit;
    this.startsAt = startsAt;
    this.endsAt = endsAt;
    this.deliveryFee = deliveryFee;
    this.dispatchNotice = dispatchNotice;
  }

  public Long getId() {
    return id;
  }

  public void setId(Long id) {
    this.id = id;
  }

  public long getSellerId() {
    return sellerId;
  }

  public long getProductId() {
    return productId;
  }

  public String getTitle() {
    return title;
  }

  public long getCategoryId() {
    return categoryId;
  }

  public long getUnitPrice() {
    return unitPrice;
  }

  public int getSupplyQuantity() {
    return supplyQuantity;
  }

  public int getPerMemberLimit() {
    return perMemberLimit;
  }

  public LocalDateTime getStartsAt() {
    return startsAt;
  }

  public LocalDateTime getEndsAt() {
    return endsAt;
  }

  public long getDeliveryFee() {
    return deliveryFee;
  }

  public String getDispatchNotice() {
    return dispatchNotice;
  }
}
