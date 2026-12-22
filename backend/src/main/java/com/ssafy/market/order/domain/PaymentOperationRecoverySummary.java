package com.ssafy.market.order.domain;

public record PaymentOperationRecoverySummary(
    int scannedOperations, int convergedOperations, int deferredOperations) {}
