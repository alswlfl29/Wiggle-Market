package com.ssafy.market.meta.dto.response;

import java.util.List;

public record CategoryItemResponse(
    String id, String code, String name, int displayOrder, List<CategoryChildResponse> children) {}
