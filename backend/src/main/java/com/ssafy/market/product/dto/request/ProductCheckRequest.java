package com.ssafy.market.product.dto.request;

public record ProductCheckRequest(
    String categoryId,
    String name,
    String modelName,
    String derivativeModel,
    String manufacturer,
    String certificationType,
    String certificationNumber) {}
