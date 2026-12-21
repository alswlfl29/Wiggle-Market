package com.ssafy.market.product.dto.response;

import java.util.List;

public record ProductCheckAssessmentResponse(
    ProductCheckInputsResponse inputs,
    List<Object> checks,
    boolean registrationAllowed,
    List<String> blockingCodes,
    List<String> guidance) {}
