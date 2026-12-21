package com.ssafy.market.common.dto;

import com.ssafy.market.common.web.ServerTime;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

public record FileSummaryResponse(
    String id,
    String purpose,
    String mimeType,
    long byteSize,
    String contentUrl,
    String createdAt) {

  public static FileSummaryResponse of(
      Long id, String purpose, String mimeType, Long byteSize, LocalDateTime createdAtUtc) {
    if (id == null) {
      return null;
    }
    Instant instant = createdAtUtc == null ? null : createdAtUtc.toInstant(ZoneOffset.UTC);
    return new FileSummaryResponse(
        Long.toString(id),
        purpose,
        mimeType,
        byteSize == null ? 0L : byteSize,
        "/api/v1/files/" + id + "/content",
        instant == null ? null : ServerTime.format(instant));
  }
}
