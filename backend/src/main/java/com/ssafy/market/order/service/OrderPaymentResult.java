package com.ssafy.market.order.service;

import com.ssafy.market.order.dto.response.OrderResultResponse;

public record OrderPaymentResult(OrderResultResponse response, boolean pending) {}
