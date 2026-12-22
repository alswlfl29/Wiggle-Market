package com.ssafy.market.batch.domain;

import java.time.LocalDateTime;

public record TicketingLogCursor(LocalDateTime lastUpdatedAt, Long lastId) {}
