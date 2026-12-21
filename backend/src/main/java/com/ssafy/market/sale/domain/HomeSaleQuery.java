package com.ssafy.market.sale.domain;

import java.time.LocalDateTime;
import java.util.List;

public record HomeSaleQuery(
    List<Long> categoryIds,
    LocalDateTime startsFromUtc,
    LocalDateTime startsBeforeUtc,
    LocalDateTime nowUtc,
    int limit) {}
