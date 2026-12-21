package com.ssafy.market.sale.domain;

import java.time.LocalDateTime;

public record ProductCheckRecord(
    String checkKind,
    String resultStatus,
    String matchStatus,
    Boolean restrictionFound,
    String resultDataJson,
    LocalDateTime checkedAt) {}
