package com.ssafy.market.meta.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

public record PolicyCategoryResponse(
    @JsonProperty("id") String id,
    @JsonProperty("code") String code,
    @JsonProperty("name") String name,
    @JsonProperty("parent_id") String parentId) {}
