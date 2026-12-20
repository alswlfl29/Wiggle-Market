package com.ssafy.market.meta.domain;

public record Region(Long id, Long parentId, String code, String name, RegionLevel level) {}
