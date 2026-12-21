package com.ssafy.market.order.dto.response;

import com.ssafy.market.common.masking.BuyerOrderAddressView;
import tools.jackson.databind.JsonNode;

public record OrderDetailResponse(
    String id,
    String orderNumber,
    String saleId,
    String productName,
    int quantity,
    long unitPrice,
    long deliveryFee,
    long totalAmount,
    String status,
    String paymentStatus,
    String allocationState,
    String createdAt,
    String expiresAt,
    String paidAt,
    String cancelledAt,
    JsonNode productSnapshot,
    String dispatchNotice,
    BuyerOrderAddressView address,
    OrderPaymentOperationResponse latestOperation) {}
