package com.ssafy.market.meta.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;

public record RegionResolveRequest(
    @JsonProperty("region_code") String regionCode, @JsonProperty("level") String level) {}
