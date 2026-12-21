package com.ssafy.market.product.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;

public record ProductCheckInputsResponse(
    String categoryId,
    String name,
    String modelName,
    @JsonInclude(JsonInclude.Include.NON_NULL) String derivativeModel,
    String manufacturer,
    String certificationType,
    String certificationNumber) {}
