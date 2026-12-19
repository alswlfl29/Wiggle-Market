package com.ssafy.market.common.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record PageResponse<T>(
    @JsonProperty("items") List<T> items,
    @JsonProperty("page") int page,
    @JsonProperty("size") int size,
    @JsonProperty("has_next") boolean hasNext) {

  public PageResponse {
    items = items == null ? List.of() : List.copyOf(items);
  }
}
