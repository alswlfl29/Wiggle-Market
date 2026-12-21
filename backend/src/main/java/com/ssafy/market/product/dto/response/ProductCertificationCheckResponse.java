package com.ssafy.market.product.dto.response;

import java.util.List;

public record ProductCertificationCheckResponse(
    String checkKind,
    String resultStatus,
    String matchStatus,
    String checkedAt,
    Boolean restrictionFound,
    ProductCheckSourceResponse source,
    List<CertificationOfficialRecordResponse> officialRecords,
    List<CheckDifferenceResponse> differences) {}
