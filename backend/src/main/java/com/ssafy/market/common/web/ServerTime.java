package com.ssafy.market.common.web;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

public final class ServerTime {

  private static final DateTimeFormatter UTC_MICROS_FORMATTER =
      DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSSSS'Z'").withZone(ZoneOffset.UTC);

  private ServerTime() {}

  public static String now(Clock clock) {
    return format(Instant.now(clock));
  }

  public static String format(Instant instant) {
    return UTC_MICROS_FORMATTER.format(instant.truncatedTo(ChronoUnit.MICROS));
  }
}
