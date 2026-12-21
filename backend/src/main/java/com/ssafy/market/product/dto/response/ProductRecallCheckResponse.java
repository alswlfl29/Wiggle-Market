package com.ssafy.market.product.dto.response;

public record ProductRecallCheckResponse(
    String checkKind,
    String resultStatus,
    String matchStatus,
    String checkedAt,
    Boolean restrictionFound,
    ProductRecallScopeCheckResponse<DomesticRecallOfficialRecordResponse> domestic,
    ProductRecallScopeCheckResponse<ForeignRecallOfficialRecordResponse> foreign) {}
