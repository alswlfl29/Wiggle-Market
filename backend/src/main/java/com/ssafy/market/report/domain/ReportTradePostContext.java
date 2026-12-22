package com.ssafy.market.report.domain;

import java.time.LocalDateTime;

public record ReportTradePostContext(long id, long authorId, LocalDateTime deletedAt) {

  public boolean isDeleted() {
    return deletedAt != null;
  }
}
