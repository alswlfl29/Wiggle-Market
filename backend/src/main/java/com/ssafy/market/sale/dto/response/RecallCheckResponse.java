package com.ssafy.market.sale.dto.response;

public record RecallCheckResponse(
    String checkKind,
    String resultStatus,
    String matchStatus,
    String checkedAt,
    Boolean restrictionFound,
    RecallScopeCheckResponse domestic,
    RecallScopeCheckResponse foreign) {}
