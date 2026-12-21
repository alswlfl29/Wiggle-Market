package com.ssafy.market.sale.domain;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record PublicSaleDetailRecord(
    long saleId,
    long productId,
    long sellerId,
    long categoryId,
    String title,
    long unitPrice,
    long deliveryFee,
    int supplyQuantity,
    int perMemberLimit,
    int heldQuantity,
    int soldQuantity,
    LocalDateTime startsAt,
    LocalDateTime endsAt,
    String dispatchNotice,
    String sellerDisplayName,
    String sellerIntroduction,
    String sellerCustomerPhone,
    String sellerStoreUrl,
    String productName,
    String modelName,
    String derivativeModel,
    String sellerSku,
    String brand,
    String manufacturer,
    LocalDate manufacturedOn,
    String manufactureDatePrecision,
    String attributeValuesJson,
    String noticeValuesJson,
    String qualityAssurance,
    String descriptionDocJson,
    String certificationType,
    String certificationNumber,
    Boolean allowCertEmpty,
    Boolean allowUnsupported,
    Boolean matchRequired) {

  public int remainingQuantity() {
    return Math.max(0, supplyQuantity - heldQuantity - soldQuantity);
  }
}
