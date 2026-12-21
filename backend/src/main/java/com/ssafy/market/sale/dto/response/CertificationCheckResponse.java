package com.ssafy.market.sale.dto.response;

import java.util.List;
import tools.jackson.databind.JsonNode;

public record CertificationCheckResponse(
    String checkKind,
    String resultStatus,
    String matchStatus,
    String checkedAt,
    Boolean restrictionFound,
    CheckSourceResponse source,
    List<JsonNode> officialRecords,
    List<JsonNode> differences) {}
