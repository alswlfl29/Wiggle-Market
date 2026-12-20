package com.ssafy.market.meta.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record CategoryListResponse(@JsonProperty("items") List<CategoryItemResponse> items) {}
