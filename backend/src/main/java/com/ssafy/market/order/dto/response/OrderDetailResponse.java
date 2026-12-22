package com.ssafy.market.order.dto.response;

import com.ssafy.market.common.masking.BuyerOrderAddressView;
import java.util.List;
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
    String paymentProvider,
    String paymentStatus,
    String allocationState,
    String cancelOrigin,
    String createdAt,
    String updatedAt,
    String expiresAt,
    String paidAt,
    String cancelledAt,
    JsonNode productSnapshot,
    String dispatchNotice,
    BuyerOrderAddressView address,
    OrderPaymentOperationResponse latestOperation,
    boolean canPay,
    boolean canCancel,
    boolean requiresResultCheck,
    String nextAction,
    List<String> noticeCodes) {

  public OrderDetailResponse {
    noticeCodes = noticeCodes == null ? List.of() : List.copyOf(noticeCodes);
  }
}
