package com.ssafy.market.meta.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

public record CategoryChildResponse(
    @JsonProperty("id") String id,
    @JsonProperty("code") String code,
    @JsonProperty("name") String name,
    @JsonProperty("display_order") int displayOrder) {}
