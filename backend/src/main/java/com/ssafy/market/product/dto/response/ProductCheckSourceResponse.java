package com.ssafy.market.product.dto.response;

import com.ssafy.market.product.external.SafetyKoreaQueryCondition;
import java.util.List;

public record ProductCheckSourceResponse(
    String provider,
    String apiId,
    String endpoint,
    String displayName,
    List<SafetyKoreaQueryCondition> queryConditions,
    String externalResultCode) {}
