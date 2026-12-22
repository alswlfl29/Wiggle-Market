package com.ssafy.market.message.dto.request;

import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.JsonNode;

public record SendMessageRequest(@NotNull JsonNode clientRequestId, @NotNull JsonNode body) {}
