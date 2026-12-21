package com.ssafy.market.order.service;

import com.ssafy.market.order.domain.OrderReservation;

public record OrderReservationResult(OrderReservation reservation, boolean created) {}
