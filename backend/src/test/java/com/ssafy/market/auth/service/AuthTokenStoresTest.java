package com.ssafy.market.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.market.auth.domain.AuthFlow;
import com.ssafy.market.auth.domain.NaverUserProfile;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class AuthTokenStoresTest {

  private static final Instant NOW = Instant.parse("2026-12-21T06:00:00Z");

  @Test
  void returnToValidatorEnforcesSafeRelativePathsAndRoleHomes() {
    AuthReturnToValidator validator = new AuthReturnToValidator();

    assertThat(validator.validateOrNull(null)).isNull();
    assertThat(validator.validateOrNull("  ")).isNull();
    assertThat(validator.validateOrNull("/sales/10?tab=qa")).isEqualTo("/sales/10?tab=qa");
    assertThatThrownBy(() -> validator.validateOrNull("https://evil.example"))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> validator.validateOrNull("//evil.example"))
        .isInstanceOf(ApiException.class);

    assertThat(validator.resolveForRole(MemberRole.MEMBER, "/me")).isEqualTo("/me");
    assertThat(validator.resolveForRole(MemberRole.MEMBER, "/seller/orders")).isEqualTo("/");
    assertThat(validator.resolveForRole(MemberRole.MEMBER, "/admin/reports")).isEqualTo("/");
    assertThat(validator.resolveForRole(MemberRole.SELLER, "/me")).isEqualTo("/seller");
    assertThat(validator.resolveForRole(MemberRole.SELLER, "/seller/sales/1"))
        .isEqualTo("/seller/sales/1");
    assertThat(validator.resolveForRole(MemberRole.ADMIN, "/seller")).isEqualTo("/admin");
    assertThat(validator.resolveForRole(MemberRole.ADMIN, "/admin/reports"))
        .isEqualTo("/admin/reports");
  }

  @Test
  void signupTicketStoreIsSingleUseFlowBoundAndExpiresAfterTenMinutes() {
    StepClock clock = new StepClock(NOW);
    SignupTicketStore store = new SignupTicketStore(clock);
    NaverUserProfile profile =
        new NaverUserProfile("sub-1", "이름", "a@example.com", "01012345678", null);

    SignupTicketStore.IssuedSignupTicket issued = store.issue(AuthFlow.MEMBER, "/me", profile);
    assertThatThrownBy(() -> store.consume(issued.ticket(), AuthFlow.SELLER))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.FORBIDDEN);

    SignupTicketStore.ConsumedSignupTicket consumed =
        store.consume(issued.ticket(), AuthFlow.MEMBER);
    assertThat(consumed.profile().subject()).isEqualTo("sub-1");
    assertThatThrownBy(() -> store.consume(issued.ticket(), AuthFlow.MEMBER))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.SIGNUP_TICKET_EXPIRED);

    SignupTicketStore.IssuedSignupTicket expiring =
        store.issue(AuthFlow.SELLER, "/seller", profile);
    clock.plus(Duration.ofMinutes(10));
    assertThatThrownBy(() -> store.consume(expiring.ticket(), AuthFlow.SELLER))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.SIGNUP_TICKET_EXPIRED);
  }

  static class StepClock extends Clock {
    private Instant now;

    StepClock(Instant now) {
      this.now = now;
    }

    void plus(Duration d) {
      this.now = this.now.plus(d);
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }
}
