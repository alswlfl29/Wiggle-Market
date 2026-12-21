package com.ssafy.market.product.external;

import java.util.Arrays;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!bootstrap")
public class SafetyKoreaProperties {

  private final String authKey;
  private final String baseUrl;
  private final int connectTimeoutMs;
  private final int readTimeoutMs;
  private final int maxAttempts;
  private final List<Long> retryDelaysMs;

  public SafetyKoreaProperties(
      @Value("${app.safety-korea.auth-key:}") String authKey,
      @Value("${app.safety-korea.base-url:https://www.safetykorea.kr/openapi/api}") String baseUrl,
      @Value("${app.safety-korea.connect-timeout-ms:5000}") int connectTimeoutMs,
      @Value("${app.safety-korea.read-timeout-ms:5000}") int readTimeoutMs,
      @Value("${app.safety-korea.max-attempts:3}") int maxAttempts,
      @Value("${app.safety-korea.retry-delays-ms:2000,4000}") String retryDelaysMs) {
    this.authKey = trimToEmpty(authKey);
    this.baseUrl = stripTrailingSlash(trimToEmpty(baseUrl));
    this.connectTimeoutMs = Math.max(500, connectTimeoutMs);
    this.readTimeoutMs = Math.max(500, readTimeoutMs);
    this.maxAttempts = Math.max(1, maxAttempts);
    this.retryDelaysMs = parseRetryDelays(retryDelaysMs);
  }

  public boolean isConfigured() {
    return !authKey.isEmpty() && !baseUrl.isEmpty();
  }

  public String authKey() {
    return authKey;
  }

  public String baseUrl() {
    return baseUrl;
  }

  public int connectTimeoutMs() {
    return connectTimeoutMs;
  }

  public int readTimeoutMs() {
    return readTimeoutMs;
  }

  public int maxAttempts() {
    return maxAttempts;
  }

  public List<Long> retryDelaysMs() {
    return retryDelaysMs;
  }

  public long retryDelayForAttempt(int attemptIndexZeroBased) {
    if (retryDelaysMs.isEmpty()) {
      return 0L;
    }
    int idx = Math.min(Math.max(0, attemptIndexZeroBased), retryDelaysMs.size() - 1);
    return retryDelaysMs.get(idx);
  }

  @Override
  public String toString() {
    return "SafetyKoreaProperties{baseUrl='"
        + baseUrl
        + "', configured="
        + isConfigured()
        + ", maxAttempts="
        + maxAttempts
        + "}";
  }

  private static List<Long> parseRetryDelays(String raw) {
    if (raw == null || raw.isBlank()) {
      return List.of(2000L, 4000L);
    }
    List<Long> parsed =
        Arrays.stream(raw.split(","))
            .map(String::trim)
            .filter(s -> !s.isEmpty())
            .map(Long::parseLong)
            .filter(v -> v >= 0L)
            .toList();
    return parsed.isEmpty() ? List.of(2000L, 4000L) : List.copyOf(parsed);
  }

  private static String trimToEmpty(String value) {
    return value == null ? "" : value.trim();
  }

  private static String stripTrailingSlash(String value) {
    String result = value;
    while (result.endsWith("/")) {
      result = result.substring(0, result.length() - 1);
    }
    return result;
  }
}
