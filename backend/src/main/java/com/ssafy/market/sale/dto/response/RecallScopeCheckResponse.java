package com.ssafy.market.sale.dto.response;

import java.util.List;
import tools.jackson.databind.JsonNode;

public record RecallScopeCheckResponse(
    String resultStatus,
    String matchStatus,
    Boolean restrictionFound,
    String checkedAt,
    CheckSourceResponse source,
    List<JsonNode> officialRecords,
    List<JsonNode> differences) {}
