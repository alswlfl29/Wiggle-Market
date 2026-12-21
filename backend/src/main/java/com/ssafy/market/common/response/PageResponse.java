package com.ssafy.market.common.response;

import java.util.List;

public record PageResponse<T>(List<T> items, int page, int size, boolean hasNext) {

  public PageResponse {
    items = items == null ? List.of() : List.copyOf(items);
  }
}
