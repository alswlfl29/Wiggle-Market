package com.ssafy.market.meta.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record RegionResponse(
    @JsonProperty("id") String id,
    @JsonProperty("parent_id") String parentId,
    @JsonProperty("code") String code,
    @JsonProperty("name") String name,
    @JsonProperty("level") String level,
    @JsonProperty("path") List<RegionPathItemResponse> path) {}
