package com.ssafy.market.auth.service;

import com.ssafy.market.auth.domain.AuthFlow;
import com.ssafy.market.auth.domain.AuthMemberRecord;
import com.ssafy.market.auth.domain.NaverUserProfile;
import com.ssafy.market.auth.dto.response.AuthExchangeAuthenticatedResponse;
import com.ssafy.market.auth.dto.response.AuthExchangeSignupRequiredResponse;
import com.ssafy.market.auth.dto.response.NaverBasicProfileResponse;
import com.ssafy.market.auth.mapper.AuthMemberMapper;
import com.ssafy.market.auth.oauth.NaverOAuthClient;
import com.ssafy.market.auth.oauth.NaverOAuthException;
import com.ssafy.market.auth.oauth.NaverOAuthProperties;
import com.ssafy.market.auth.security.MemberJwtService;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.auth.security.SignedCsrfService;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.common.masking.MemberSelfProfileView;
import com.ssafy.market.common.masking.PiiViewMapper;
import com.ssafy.market.common.web.ServerTime;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;

@Service
@Profile("!bootstrap")
@RequiredArgsConstructor
public class NaverAuthService {

  private static final String MODE_AUTHENTICATED = "AUTHENTICATED";
  private static final String MODE_SIGNUP_REQUIRED = "SIGNUP_REQUIRED";

  private final NaverOAuthClient naverOAuthClient;
  private final NaverOAuthProperties properties;
  private final OAuthStateStore stateStore;
  private final OAuthExchangeCodeStore exchangeCodeStore;
  private final SignupTicketStore signupTicketStore;
  private final AuthReturnToValidator returnToValidator;
  private final AuthMemberMapper authMemberMapper;
  private final PiiViewMapper piiViewMapper;
  private final MemberJwtService jwtService;
  private final SignedCsrfService csrfService;
  private final Clock clock;

  public AuthorizeStartResult startAuthorize(String rawFlow, String rawReturnTo) {
    AuthFlow flow =
        AuthFlow.parse(rawFlow)
            .orElseThrow(() ->
                new ApiException(
                    CommonErrorCode.INVALID_INPUT,
                    CommonErrorCode.INVALID_INPUT.defaultMessage(),
                    List.of(
                        new FieldErrorItem(
                            "flow", "INVALID_VALUE", "flow는 MEMBER 또는 SELLER여야 합니다."))));
    String returnTo = returnToValidator.validateOrNull(rawReturnTo);
    if (!naverOAuthClient.isConfigured()) {
      throw new ApiException(CommonErrorCode.SERVICE_UNAVAILABLE);
    }
    OAuthStateStore.IssuedState issued = stateStore.issue(flow, returnTo);
    URI location = naverOAuthClient.buildAuthorizeUri(issued.state());
    return new AuthorizeStartResult(
        location, issued.cookieToken(), OAuthStateStore.TTL.toSeconds());
  }

  public URI handleCallback(
      String code, String state, String providerError, String stateCookieToken) {
    if (providerError != null && !providerError.isBlank()) {
      stateStore.discard(state);
      String errorCode =
          "access_denied".equals(providerError.trim()) ? "OAUTH_CANCELLED" : "OAUTH_PROVIDER_ERROR";
      return buildFailureRedirect(errorCode);
    }
    if (code == null || code.isBlank() || state == null || state.isBlank()) {
      return buildFailureRedirect("OAUTH_STATE_INVALID");
    }
    Optional<OAuthStateStore.ConsumedState> consumed =
        stateStore.consume(state.trim(), stateCookieToken);
    if (consumed.isEmpty()) {
      return buildFailureRedirect("OAUTH_STATE_INVALID");
    }
    NaverUserProfile profile;
    try {
      profile = naverOAuthClient.fetchProfile(code.trim(), state.trim());
    } catch (NaverOAuthException ex) {
      return buildFailureRedirect(ex.failureCode());
    } catch (RuntimeException ex) {
      return buildFailureRedirect("OAUTH_PROVIDER_ERROR");
    }
    OAuthExchangeCodeStore.IssuedExchangeCode issued =
        exchangeCodeStore.issue(consumed.get().flow(), consumed.get().returnTo(), profile);
    return UriComponentsBuilder.fromUriString(properties.appCallbackUrl())
        .fragment("exchange_code=" + issued.code())
        .build(true)
        .toUri();
  }

  public AuthExchangeOutcome exchangeCode(String exchangeCode) {
    OAuthExchangeCodeStore.ConsumedExchangeCode consumed =
        exchangeCodeStore.consume(exchangeCode.trim());
    Optional<AuthMemberRecord> existing =
        authMemberMapper.findByNaverSubject(consumed.profile().subject());
    if (existing.isPresent()) {
      return issueAuthenticatedOutcome(existing.get(), consumed.returnTo());
    }
    return issueSignupRequiredOutcome(consumed);
  }

  private AuthExchangeOutcome.Authenticated issueAuthenticatedOutcome(
      AuthMemberRecord member, String requestedReturnTo) {
    MemberRole currentRole = parseRole(member.roleCode());
    String resolvedReturnTo = returnToValidator.resolveForRole(currentRole, requestedReturnTo);
    Instant issuedAt = clock.instant().truncatedTo(ChronoUnit.SECONDS);
    Instant expiresAt = issuedAt.plus(MemberJwtService.LIFETIME);
    String jwt = jwtService.issue(member.id());
    String csrf = csrfService.issue(jwt);
    MemberSelfProfileView profileView =
        piiViewMapper.toMemberSelfProfile(
            Long.toString(member.id()),
            currentRole.name(),
            member.name(),
            member.email(),
            member.phone(),
            member.nickname(),
            member.profileImageUrl(),
            member.region());
    AuthExchangeAuthenticatedResponse body =
        new AuthExchangeAuthenticatedResponse(
            MODE_AUTHENTICATED, ServerTime.format(expiresAt), profileView, resolvedReturnTo);
    return new AuthExchangeOutcome.Authenticated(
        body, jwt, csrf, MemberJwtService.LIFETIME.toSeconds());
  }

  private AuthExchangeOutcome.SignupRequired issueSignupRequiredOutcome(
      OAuthExchangeCodeStore.ConsumedExchangeCode consumed) {
    NaverUserProfile profile = consumed.profile();
    String resolvedReturnTo = returnToValidator.resolveForSignup(consumed.returnTo());
    SignupTicketStore.IssuedSignupTicket issuedTicket =
        signupTicketStore.issue(consumed.flow(), resolvedReturnTo, profile);
    String csrf = csrfService.issue(issuedTicket.ticket());
    NaverBasicProfileResponse basic =
        new NaverBasicProfileResponse(
            profile.name(), profile.email(), profile.phone(), profile.profileImageUrl());
    List<String> missingFields = resolveMissingFields(consumed.flow(), profile);
    AuthExchangeSignupRequiredResponse body =
        new AuthExchangeSignupRequiredResponse(
            MODE_SIGNUP_REQUIRED,
            ServerTime.format(issuedTicket.expiresAt()),
            consumed.flow().name(),
            basic,
            missingFields,
            resolvedReturnTo);
    return new AuthExchangeOutcome.SignupRequired(
        body, issuedTicket.ticket(), csrf, SignupTicketStore.TTL.toSeconds());
  }

  private List<String> resolveMissingFields(AuthFlow flow, NaverUserProfile profile) {
    List<String> missing = new ArrayList<>();
    if (profile.name() == null) {
      missing.add("name");
    }
    if (profile.email() == null) {
      missing.add("email");
    }
    if (profile.phone() == null) {
      missing.add("phone");
    }
    if (flow == AuthFlow.MEMBER) {
      missing.add("nickname");
      missing.add("region_code");
      missing.add("region_level");
    } else {
      missing.add("legal_name");
      missing.add("postal_code");
      missing.add("road_address");
      missing.add("display_name");
      missing.add("introduction");
      missing.add("customer_phone");
      missing.add("region_code");
      missing.add("region_level");
    }
    return List.copyOf(missing);
  }

  private MemberRole parseRole(String roleCode) {
    try {
      return MemberRole.valueOf(roleCode);
    } catch (IllegalArgumentException | NullPointerException ex) {
      throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
    }
  }

  private URI buildFailureRedirect(String errorCode) {
    return UriComponentsBuilder.fromUriString(properties.appCallbackUrl())
        .fragment("error=" + errorCode)
        .build(true)
        .toUri();
  }

  public record AuthorizeStartResult(URI location, String stateCookieToken, long maxAgeSeconds) {}

  public sealed interface AuthExchangeOutcome {
    record Authenticated(
        AuthExchangeAuthenticatedResponse body,
        String authJwt,
        String csrfToken,
        long maxAgeSeconds)
        implements AuthExchangeOutcome {}

    record SignupRequired(
        AuthExchangeSignupRequiredResponse body,
        String signupTicket,
        String csrfToken,
        long maxAgeSeconds)
        implements AuthExchangeOutcome {}
  }
}
