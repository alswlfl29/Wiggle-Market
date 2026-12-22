package com.ssafy.market.sale.dto.response;

import com.ssafy.market.common.masking.SellerMaskedRecipientView;
import com.ssafy.market.order.dto.response.OrderPaymentOperationResponse;
import tools.jackson.databind.JsonNode;

public record SellerOrderDetailResponse(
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
    SellerMaskedRecipientView recipientMasked,
    OrderPaymentOperationResponse latestOperation) {}
