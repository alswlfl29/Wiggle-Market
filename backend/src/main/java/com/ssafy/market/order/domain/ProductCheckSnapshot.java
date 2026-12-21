package com.ssafy.market.order.domain;

public record ProductCheckSnapshot(
    String checkKind, String resultStatus, String matchStatus, Boolean restrictionFound) {}
