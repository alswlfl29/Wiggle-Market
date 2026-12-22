package com.ssafy.market.trade.domain;

import java.time.LocalDateTime;

public record MyTradeHistoryRow(
    long postId,
    String postTitle,
    TradeType postTradeType,
    long postPrice,
    TradeStatus postStatus,
    long postRegionId,
    long postCategoryId,
    LocalDateTime postDeletedAt,
    Long imageId,
    String imagePurpose,
    String imageMimeType,
    Long imageByteSize,
    LocalDateTime imageCreatedAt,
    LocalDateTime postCreatedAt,
    LocalDateTime postUpdatedAt,
    long reservationId,
    long reservedMemberId,
    String reservedMemberNickname,
    TradeReservationStatus reservationStatus,
    LocalDateTime reservationCreatedAt,
    LocalDateTime reservationEndedAt) {}
