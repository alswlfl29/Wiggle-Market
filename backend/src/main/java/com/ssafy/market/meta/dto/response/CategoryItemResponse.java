package com.ssafy.market.meta.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record CategoryItemResponse(
    @JsonProperty("id") String id,
    @JsonProperty("code") String code,
    @JsonProperty("name") String name,
    @JsonProperty("display_order") int displayOrder,
    @JsonProperty("children") List<CategoryChildResponse> children) {}
