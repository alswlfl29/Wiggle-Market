package com.ssafy.market.order.dto.response;

import com.ssafy.market.common.web.ServerTime;
import com.ssafy.market.order.domain.OrderPaymentOperationSummary;
import java.time.ZoneOffset;

public record OrderPaymentOperationResponse(
    String id,
    String kind,
    String origin,
    String status,
    String errorCode,
    String finishedAt,
    String createdAt,
    String updatedAt) {

  public static OrderPaymentOperationResponse from(OrderPaymentOperationSummary summary) {
    if (summary == null) {
      return null;
    }
    return new OrderPaymentOperationResponse(
        String.valueOf(summary.id()),
        summary.kind(),
        summary.origin(),
        summary.status(),
        summary.errorCode(),
        summary.finishedAt() == null
            ? null
            : ServerTime.format(summary.finishedAt().toInstant(ZoneOffset.UTC)),
        ServerTime.format(summary.createdAt().toInstant(ZoneOffset.UTC)),
        ServerTime.format(summary.updatedAt().toInstant(ZoneOffset.UTC)));
  }
}
