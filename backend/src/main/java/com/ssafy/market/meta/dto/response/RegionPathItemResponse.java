package com.ssafy.market.meta.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

public record RegionPathItemResponse(
    @JsonProperty("id") String id,
    @JsonProperty("name") String name,
    @JsonProperty("level") String level) {}
