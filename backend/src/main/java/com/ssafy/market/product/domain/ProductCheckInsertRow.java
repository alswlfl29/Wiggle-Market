package com.ssafy.market.product.domain;

import java.time.LocalDateTime;

public record ProductCheckInsertRow(
    long productId,
    String checkKind,
    String resultStatus,
    String matchStatus,
    Boolean restrictionFound,
    String resultDataJson,
    LocalDateTime checkedAt) {}
