package com.ssafy.market.product.domain;

import java.util.List;
import tools.jackson.databind.JsonNode;

public record ValidatedTiptapDescription(
    JsonNode normalizedDoc, String serializedJson, List<Long> distinctImageFileIds) {}
