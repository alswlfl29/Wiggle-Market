package com.ssafy.market.meta.dto.response;

import java.util.List;

public record RegionResponse(
    String id,
    String parentId,
    String code,
    String name,
    String level,
    List<RegionPathItemResponse> path) {}
