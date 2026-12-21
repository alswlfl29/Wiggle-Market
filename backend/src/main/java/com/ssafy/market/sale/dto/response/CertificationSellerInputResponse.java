package com.ssafy.market.sale.dto.response;

public record CertificationSellerInputResponse(
    String categoryId,
    String name,
    String modelName,
    String manufacturer,
    String certificationType,
    String certificationNumber) {}
