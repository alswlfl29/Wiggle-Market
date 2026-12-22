package com.ssafy.market.message.dto.request;

import tools.jackson.databind.JsonNode;

public record SaveSeenRequest(JsonNode seenSequence) {}
