package com.ssafy.market.auth.service;

import com.ssafy.market.auth.domain.AuthFlow;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

@Component
public class OAuthStateStore {

  public static final Duration TTL = Duration.ofMinutes(10);

  private final Clock clock;
  private final SecureRandom random = new SecureRandom();
  private final ConcurrentHashMap<String, StateEntry> entries = new ConcurrentHashMap<>();

  public OAuthStateStore(Clock clock) {
    this.clock = clock;
  }

  public IssuedState issue(AuthFlow flow, String returnTo) {
    evictExpired();
    String state = randomToken();
    String cookieToken = randomToken();
    Instant expiresAt = clock.instant().plus(TTL);
    entries.put(state, new StateEntry(flow, returnTo, sha256(cookieToken), expiresAt));
    return new IssuedState(state, cookieToken, expiresAt);
  }

  public Optional<ConsumedState> consume(String state, String cookieToken) {
    if (state == null || state.isBlank() || cookieToken == null || cookieToken.isBlank()) {
      return Optional.empty();
    }
    StateEntry entry = entries.remove(state);
    if (entry == null) {
      return Optional.empty();
    }
    if (!clock.instant().isBefore(entry.expiresAt())) {
      return Optional.empty();
    }
    if (!MessageDigest.isEqual(entry.cookieTokenHash(), sha256(cookieToken))) {
      return Optional.empty();
    }
    return Optional.of(new ConsumedState(entry.flow(), entry.returnTo()));
  }

  public void discard(String state) {
    if (state != null && !state.isBlank()) {
      entries.remove(state);
    }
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

  private static byte[] sha256(String value) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
    } catch (NoSuchAlgorithmException ex) {
      throw new IllegalStateException("SHA-256 unavailable", ex);
    }
  }

  public record IssuedState(String state, String cookieToken, Instant expiresAt) {}

  public record ConsumedState(AuthFlow flow, String returnTo) {}

  private record StateEntry(
      AuthFlow flow, String returnTo, byte[] cookieTokenHash, Instant expiresAt) {}
}
