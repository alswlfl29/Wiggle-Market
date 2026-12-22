package com.ssafy.market.product.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.ssafy.market.common.masking.PublicSellerProfileView;
import com.ssafy.market.sale.dto.response.SaleFileImageResponse;
import com.ssafy.market.sale.dto.response.SaleProductDetailResponse;
import com.ssafy.market.sale.dto.response.SaleViewerContextResponse;

public record SellerSaleRegistrationResponse(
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
    @JsonInclude(JsonInclude.Include.NON_NULL) SaleViewerContextResponse viewer,
    int productVersion,
    int saleVersion,
    int supplyQuantity,
    int heldQuantity,
    int soldQuantity,
    boolean canEdit,
    String createdAt,
    String updatedAt) {}
