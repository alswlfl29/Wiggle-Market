package com.ssafy.market.trade.dto.response;

public record TradeDetailViewerResponse(
    boolean isAuthor, boolean canEdit, boolean canDelete, boolean canMessage) {}
