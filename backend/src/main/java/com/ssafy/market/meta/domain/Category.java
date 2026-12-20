package com.ssafy.market.meta.domain;

public record Category(Long id, Long parentId, String code, String name, int displayOrder) {}
