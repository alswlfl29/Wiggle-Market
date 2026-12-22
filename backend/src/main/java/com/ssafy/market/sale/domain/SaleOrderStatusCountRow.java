package com.ssafy.market.sale.domain;

import com.ssafy.market.order.domain.OrderStatus;

public record SaleOrderStatusCountRow(long saleId, OrderStatus status, long count) {}
