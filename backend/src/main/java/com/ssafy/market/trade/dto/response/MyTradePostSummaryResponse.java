package com.ssafy.market.trade.dto.response;

import com.ssafy.market.common.dto.FileSummaryResponse;
import com.ssafy.market.meta.dto.response.RegionResponse;

public record MyTradePostSummaryResponse(
    String id,
    String title,
    String tradeType,
    long price,
    String status,
    boolean deleted,
    RegionResponse region,
    String categoryId,
    FileSummaryResponse representativeImage,
    String createdAt,
    String updatedAt) {}
