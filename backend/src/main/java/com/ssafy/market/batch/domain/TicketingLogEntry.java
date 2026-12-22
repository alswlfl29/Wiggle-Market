package com.ssafy.market.batch.domain;

import java.time.LocalDateTime;
import java.util.Map;

public record TicketingLogEntry(
    TicketingLogSource source,
    Long recordId,
    Long jobExecutionId,
    LocalDateTime collectedAt,
    LocalDateTime recordCreatedAt,
    LocalDateTime recordUpdatedAt,
    Map<String, Object> payload) {}
