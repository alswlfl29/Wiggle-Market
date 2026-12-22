package com.ssafy.market.sale.dto.response;

import com.ssafy.market.common.dto.FileSummaryResponse;
import com.ssafy.market.common.masking.PublicSellerProfileView;
import com.ssafy.market.order.dto.response.OrderStatusCountsResponse;
import com.ssafy.market.question.dto.response.QuestionCounts;

public record SellerSaleIndexResponse(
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
    int remainingQuantity,
    OrderStatusCountsResponse orderCounts,
    QuestionCounts questionCounts) {}
