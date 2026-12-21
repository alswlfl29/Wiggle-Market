package com.ssafy.market.sale.dto.response;

import java.util.List;

public record SaleViewerContextResponse(
    Integer remainingLimit,
    Integer purchasableQuantity,
    List<String> pendingOrderIds,
    String action,
    String role) {}
