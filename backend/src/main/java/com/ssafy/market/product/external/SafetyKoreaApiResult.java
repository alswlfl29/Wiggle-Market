package com.ssafy.market.product.external;

import tools.jackson.databind.JsonNode;

public record SafetyKoreaApiResult(
    SafetyKoreaStatus status,
    String externalResultCode,
    JsonNode resultData,
    String checkedAt,
    int attempts) {}
