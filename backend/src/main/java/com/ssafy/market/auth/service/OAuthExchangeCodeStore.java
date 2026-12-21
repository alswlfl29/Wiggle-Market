package com.ssafy.market.auth.service;

import com.ssafy.market.auth.domain.AuthFlow;
import com.ssafy.market.auth.domain.NaverUserProfile;
import com.ssafy.market.auth.error.AuthErrorCode;
import com.ssafy.market.common.error.ApiException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.stereotype.Component;

@Component
public class OAuthExchangeCodeStore {

  public static final Duration TTL = Duration.ofMinutes(5);

  private final Clock clock;
  private final SecureRandom random = new SecureRandom();
  private final ConcurrentHashMap<String, ExchangeEntry> entries = new ConcurrentHashMap<>();

  public OAuthExchangeCodeStore(Clock clock) {
    this.clock = clock;
  }

  public IssuedExchangeCode issue(AuthFlow flow, String returnTo, NaverUserProfile profile) {
    evictExpired();
    String code = randomToken();
    Instant expiresAt = clock.instant().plus(TTL);
    entries.put(code, new ExchangeEntry(flow, returnTo, profile, expiresAt, new AtomicBoolean()));
    return new IssuedExchangeCode(code, expiresAt);
  }

  public ConsumedExchangeCode consume(String code) {
    evictExpired();
    if (code == null || code.isBlank()) {
      throw new ApiException(AuthErrorCode.OAUTH_EXCHANGE_EXPIRED);
    }
    ExchangeEntry entry = entries.get(code);
    if (entry == null) {
      throw new ApiException(AuthErrorCode.OAUTH_EXCHANGE_EXPIRED);
    }
    if (!clock.instant().isBefore(entry.expiresAt())) {
      entries.remove(code, entry);
      throw new ApiException(AuthErrorCode.OAUTH_EXCHANGE_EXPIRED);
    }
    if (!entry.consumed().compareAndSet(false, true)) {
      throw new ApiException(AuthErrorCode.OAUTH_CODE_USED);
    }
    return new ConsumedExchangeCode(entry.flow(), entry.returnTo(), entry.profile());
  }

  private void evictExpired() {
    Instant now = clock.instant();
    entries.entrySet().removeIf(entry -> !now.isBefore(entry.getValue().expiresAt()));
  }

  private String randomToken() {
    byte[] bytes = new byte[32];
    random.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  public record IssuedExchangeCode(String code, Instant expiresAt) {}

  public record ConsumedExchangeCode(AuthFlow flow, String returnTo, NaverUserProfile profile) {}

  private record ExchangeEntry(
      AuthFlow flow,
      String returnTo,
      NaverUserProfile profile,
      Instant expiresAt,
      AtomicBoolean consumed) {}
}
