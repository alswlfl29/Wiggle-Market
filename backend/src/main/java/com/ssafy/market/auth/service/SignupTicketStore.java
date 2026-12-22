package com.ssafy.market.auth.service;

import com.ssafy.market.auth.domain.AuthFlow;
import com.ssafy.market.auth.domain.NaverUserProfile;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Component;

@Component
public class SignupTicketStore {

  public static final Duration TTL = Duration.ofMinutes(10);

  private final Clock clock;
  private final SecureRandom random = new SecureRandom();
  private final ConcurrentHashMap<String, TicketEntry> entries = new ConcurrentHashMap<>();

  public SignupTicketStore(Clock clock) {
    this.clock = clock;
  }

  public IssuedSignupTicket issue(AuthFlow flow, String returnTo, NaverUserProfile profile) {
    evictExpired();
    String ticket = randomToken();
    Instant expiresAt = clock.instant().plus(TTL);
    entries.put(
        ticket,
        new TicketEntry(
            flow, returnTo, profile, expiresAt, new AtomicReference<>(TicketState.AVAILABLE)));
    return new IssuedSignupTicket(ticket, expiresAt);
  }

  /** 검증·트랜잭션 진행 동안 티켓을 점유한다. 실패 시 {@link #release(String)}로 복구한다. */
  public ConsumedSignupTicket acquire(String ticket, AuthFlow expectedFlow) {
    TicketEntry entry = validateEntry(ticket, expectedFlow);
    if (!entry.state().compareAndSet(TicketState.AVAILABLE, TicketState.IN_FLIGHT)) {
      TicketState current = entry.state().get();
      if (current == TicketState.IN_FLIGHT) {
        throw new ApiException(CommonErrorCode.STATE_CONFLICT, "가입 요청이 이미 처리 중입니다.");
      }
      throw new ApiException(CommonErrorCode.SIGNUP_TICKET_EXPIRED);
    }
    return new ConsumedSignupTicket(entry.flow(), entry.returnTo(), entry.profile());
  }

  /** 가입 커밋이 완료된 티켓을 영구 소모한다. */
  public void complete(String ticket) {
    if (ticket == null || ticket.isBlank()) {
      return;
    }
    TicketEntry entry = entries.get(ticket);
    if (entry != null) {
      entry.state().set(TicketState.CONSUMED);
      entries.remove(ticket, entry);
    }
  }

  /** 검증·저장 실패로 롤백된 경우 TTL 내 재시도를 허용하기 위해 점유를 해제한다. */
  public void release(String ticket) {
    if (ticket == null || ticket.isBlank()) {
      return;
    }
    TicketEntry entry = entries.get(ticket);
    if (entry != null) {
      entry.state().compareAndSet(TicketState.IN_FLIGHT, TicketState.AVAILABLE);
    }
  }

  public ConsumedSignupTicket consume(String ticket, AuthFlow expectedFlow) {
    TicketEntry entry = validateEntry(ticket, expectedFlow);
    if (!entry.state().compareAndSet(TicketState.AVAILABLE, TicketState.CONSUMED)) {
      throw new ApiException(CommonErrorCode.SIGNUP_TICKET_EXPIRED);
    }
    entries.remove(ticket, entry);
    return new ConsumedSignupTicket(entry.flow(), entry.returnTo(), entry.profile());
  }

  private TicketEntry validateEntry(String ticket, AuthFlow expectedFlow) {
    evictExpired();
    if (ticket == null || ticket.isBlank()) {
      throw new ApiException(CommonErrorCode.SIGNUP_TICKET_EXPIRED);
    }
    TicketEntry entry = entries.get(ticket);
    if (entry == null || !clock.instant().isBefore(entry.expiresAt())) {
      if (entry != null) {
        entries.remove(ticket, entry);
      }
      throw new ApiException(CommonErrorCode.SIGNUP_TICKET_EXPIRED);
    }
    if (expectedFlow != null && entry.flow() != expectedFlow) {
      throw new ApiException(CommonErrorCode.FORBIDDEN);
    }
    return entry;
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

  private enum TicketState {
    AVAILABLE,
    IN_FLIGHT,
    CONSUMED
  }

  public record IssuedSignupTicket(String ticket, Instant expiresAt) {}

  public record ConsumedSignupTicket(AuthFlow flow, String returnTo, NaverUserProfile profile) {}

  private record TicketEntry(
      AuthFlow flow,
      String returnTo,
      NaverUserProfile profile,
      Instant expiresAt,
      AtomicReference<TicketState> state) {}
}
