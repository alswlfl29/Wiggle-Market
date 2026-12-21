package com.ssafy.market.sale.dto.response;

import com.ssafy.market.common.dto.FileSummaryResponse;
import com.ssafy.market.common.masking.PublicSellerProfileView;

public record SaleSummaryResponse(
    String id,
    String productId,
    String title,
    String categoryId,
    PublicSellerProfileView seller,
    FileSummaryResponse representativeImage,
    long unitPrice,
    long deliveryFee,
    String startsAt,
    String endsAt,
    String displayStatus,
    int remainingQuantity) {}
