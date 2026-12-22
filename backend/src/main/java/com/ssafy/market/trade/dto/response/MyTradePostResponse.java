package com.ssafy.market.trade.dto.response;

import com.ssafy.market.common.dto.FileSummaryResponse;
import com.ssafy.market.meta.dto.response.RegionResponse;

public record MyTradePostResponse(
    String id,
    String title,
    String tradeType,
    long price,
    String status,
    RegionResponse region,
    String categoryId,
    FileSummaryResponse representativeImage,
    String createdAt,
    String updatedAt,
    int conversationCount,
    int newMessageCount) {}
