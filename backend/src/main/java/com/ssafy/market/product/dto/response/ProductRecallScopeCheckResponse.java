package com.ssafy.market.product.dto.response;

import java.util.List;

public record ProductRecallScopeCheckResponse<T>(
    String resultStatus,
    String matchStatus,
    Boolean restrictionFound,
    String checkedAt,
    ProductCheckSourceResponse source,
    List<T> officialRecords,
    List<CheckDifferenceResponse> differences) {}
