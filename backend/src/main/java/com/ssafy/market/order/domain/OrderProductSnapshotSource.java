package com.ssafy.market.order.domain;

import java.time.LocalDate;

public record OrderProductSnapshotSource(
    long productId,
    long categoryId,
    String name,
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
    long sellerId,
    String sellerDisplayName,
    String sellerIntroduction,
    String sellerCustomerPhone,
    String sellerStoreUrl) {}
