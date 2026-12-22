package com.ssafy.market.order.external;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!bootstrap")
public class TossPaymentProperties {

  private final String secretKey;
  private final String baseUrl;
  private final int connectTimeoutMs;
  private final int readTimeoutMs;

  public TossPaymentProperties(
      @Value("${app.payment.toss.secret-key:}") String secretKey,
      @Value("${app.payment.toss.base-url:https://api.tosspayments.com}") String baseUrl,
      @Value("${app.payment.toss.connect-timeout-ms:5000}") int connectTimeoutMs,
      @Value("${app.payment.toss.read-timeout-ms:10000}") int readTimeoutMs) {
    this.secretKey = trimToEmpty(secretKey);
    this.baseUrl = stripTrailingSlash(trimToEmpty(baseUrl));
    this.connectTimeoutMs = Math.max(500, connectTimeoutMs);
    this.readTimeoutMs = Math.max(500, readTimeoutMs);
  }

  public boolean isConfigured() {
    return !secretKey.isEmpty() && !baseUrl.isEmpty();
  }

  public String secretKey() {
    return secretKey;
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

  @Override
  public String toString() {
    return "TossPaymentProperties{baseUrl='" + baseUrl + "', configured=" + isConfigured() + "}";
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
