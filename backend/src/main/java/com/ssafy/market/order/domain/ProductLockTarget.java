package com.ssafy.market.order.domain;

public record ProductLockTarget(
    long id,
    long categoryId,
    String certificationType,
    Boolean allowCertEmpty,
    Boolean allowUnsupported,
    Boolean matchRequired) {}
