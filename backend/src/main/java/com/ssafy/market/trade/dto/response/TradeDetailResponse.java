package com.ssafy.market.trade.dto.response;

import com.ssafy.market.common.dto.FileSummaryResponse;
import com.ssafy.market.meta.dto.response.RegionResponse;
import java.util.List;

public record TradeDetailResponse(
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
    String body,
    String meetingPlace,
    List<FileSummaryResponse> images,
    TradeMemberResponse author,
    TradeDetailViewerResponse viewer) {}
