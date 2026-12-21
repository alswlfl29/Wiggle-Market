package com.ssafy.market.sale.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.ssafy.market.common.masking.PublicSellerProfileView;

public record SaleDetailResponse(
    String id,
    String productId,
    String title,
    String categoryId,
    PublicSellerProfileView seller,
    SaleFileImageResponse representativeImage,
    long unitPrice,
    long deliveryFee,
    String startsAt,
    String endsAt,
    String displayStatus,
    int remainingQuantity,
    SaleProductDetailResponse product,
    int perMemberLimit,
    String dispatchNotice,
    @JsonInclude(JsonInclude.Include.NON_NULL) SaleViewerContextResponse viewer) {}
