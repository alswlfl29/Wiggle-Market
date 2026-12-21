package com.ssafy.market.order.domain;

public record OrderReservationLookup(long id, long buyerId, long saleId, int quantity) {}
