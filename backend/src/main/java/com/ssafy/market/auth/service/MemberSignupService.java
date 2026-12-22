package com.ssafy.market.auth.service;

import com.ssafy.market.auth.domain.AuthFlow;
import com.ssafy.market.auth.domain.AuthMemberRecord;
import com.ssafy.market.auth.domain.NaverUserProfile;
import com.ssafy.market.auth.domain.NewMemberCommand;
import com.ssafy.market.auth.dto.request.MemberSignupBasicRequest;
import com.ssafy.market.auth.dto.request.MemberSignupRequest;
import com.ssafy.market.auth.dto.response.MemberSignupResponse;
import com.ssafy.market.auth.security.MemberJwtService;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.auth.security.SignedCsrfService;
import com.ssafy.market.common.crypto.PiiNormalizer;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.common.masking.MemberSelfProfileView;
import com.ssafy.market.common.masking.PiiViewMapper;
import com.ssafy.market.common.web.ServerTime;
import com.ssafy.market.meta.domain.ResolvedMemberRegion;
import com.ssafy.market.meta.service.RegionService;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("!bootstrap")
@RequiredArgsConstructor
public class MemberSignupService {

  private static final int MAX_NAME_LENGTH = 100;
  private static final int MAX_EMAIL_LENGTH = 320;
  private static final int MIN_NICKNAME_LENGTH = 2;
  private static final int MAX_NICKNAME_LENGTH = 20;
  private static final int MAX_PROFILE_IMAGE_URL_LENGTH = 2048;
  private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
  private static final Pattern PHONE_PATTERN = Pattern.compile("^[0-9]{9,11}$");

  private final SignupTicketStore signupTicketStore;
  private final RegionService regionService;
  private final MemberAccountWriter memberAccountWriter;
  private final AuthReturnToValidator returnToValidator;
  private final PiiViewMapper piiViewMapper;
  private final MemberJwtService jwtService;
  private final SignedCsrfService csrfService;
  private final Clock clock;

  public MemberSignupOutcome signupMember(String signupTicket, MemberSignupRequest request) {
    SignupTicketStore.ConsumedSignupTicket acquired =
        signupTicketStore.acquire(signupTicket, AuthFlow.MEMBER);
    boolean completed = false;
    try {
      ValidatedSignupInput validated = validateAndBuildInput(acquired.profile(), request);
      NewMemberCommand command =
          new NewMemberCommand(
              acquired.profile().subject(),
              validated.name(),
              validated.email(),
              validated.phone(),
              validated.nickname(),
              validated.profileImageUrl(),
              validated.regionName());
      AuthMemberRecord created =
          memberAccountWriter.createMemberWithRole(command, MemberRole.MEMBER);

      signupTicketStore.complete(signupTicket);
      completed = true;

      String resolvedReturnTo =
          returnToValidator.resolveForRole(MemberRole.MEMBER, acquired.returnTo());
      Instant issuedAt = clock.instant().truncatedTo(ChronoUnit.SECONDS);
      Instant expiresAt = issuedAt.plus(MemberJwtService.LIFETIME);
      String jwt = jwtService.issue(created.id());
      String csrf = csrfService.issue(jwt);
      MemberSelfProfileView profileView =
          piiViewMapper.toMemberSelfProfile(
              Long.toString(created.id()),
              created.roleCode(),
              created.name(),
              created.email(),
              created.phone(),
              created.nickname(),
              created.profileImageUrl(),
              created.region());
      MemberSignupResponse body =
          new MemberSignupResponse(ServerTime.format(expiresAt), profileView, resolvedReturnTo);
      return new MemberSignupOutcome(body, jwt, csrf, MemberJwtService.LIFETIME.toSeconds());
    } finally {
      if (!completed) {
        signupTicketStore.release(signupTicket);
      }
    }
  }

  private ValidatedSignupInput validateAndBuildInput(
      NaverUserProfile ticketProfile, MemberSignupRequest request) {
    if (request == null) {
      throw new ApiException(CommonErrorCode.INVALID_INPUT, "가입 입력값을 확인해 주세요.");
    }

    List<FieldErrorItem> errors = new ArrayList<>();
    MemberSignupBasicRequest basic = request.basic();
    String name = null;
    String email = null;
    String phone = null;
    String profileImageUrl = null;

    if (basic == null) {
      errors.add(new FieldErrorItem("basic", "REQUIRED", "기본정보는 필수입니다."));
    } else {
      name = resolveName(ticketProfile.name(), basic.name(), errors);
      email = resolveEmail(ticketProfile.email(), basic.email(), errors);
      phone = resolvePhone(ticketProfile.phone(), basic.phone(), errors);
      profileImageUrl =
          resolveProfileImageUrl(ticketProfile.profileImageUrl(), basic.profileImageUrl(), errors);
    }

    String nickname = validateNickname(request.nickname(), errors);

    if (!Boolean.TRUE.equals(request.termsAgreed())) {
      errors.add(new FieldErrorItem("terms_agreed", "REQUIRED", "이용약관 동의는 필수입니다."));
    }
    if (!Boolean.TRUE.equals(request.privacyAgreed())) {
      errors.add(new FieldErrorItem("privacy_agreed", "REQUIRED", "개인정보 수집 및 이용 동의는 필수입니다."));
    }

    ResolvedMemberRegion resolvedRegion = null;
    try {
      resolvedRegion =
          regionService.resolveForMemberRegistration(request.regionCode(), request.regionLevel());
    } catch (ApiException ex) {
      if (ex.errorCode() == CommonErrorCode.INVALID_INPUT && !ex.fields().isEmpty()) {
        errors.addAll(ex.fields());
      } else {
        throw ex;
      }
    }

    if (!errors.isEmpty()) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT, "가입 입력값을 확인해 주세요.", List.copyOf(errors));
    }

    return new ValidatedSignupInput(
        name, email, phone, profileImageUrl, nickname, resolvedRegion.memberRegionName());
  }

  private String resolveName(String ticketName, String rawSubmitted, List<FieldErrorItem> errors) {
    String submitted = PiiNormalizer.normalizeText(rawSubmitted);
    if (ticketName != null) {
      if (submitted == null || !ticketName.equals(submitted)) {
        errors.add(new FieldErrorItem("basic.name", "MISMATCH", "네이버 인증 정보와 일치하지 않습니다."));
        return null;
      }
      if (codePointLength(ticketName) > MAX_NAME_LENGTH) {
        errors.add(new FieldErrorItem("basic.name", "INVALID_LENGTH", "이름은 100자 이하로 입력해 주세요."));
        return null;
      }
      return ticketName;
    }
    if (submitted == null) {
      errors.add(new FieldErrorItem("basic.name", "REQUIRED", "이름을 입력해 주세요."));
      return null;
    }
    int length = codePointLength(submitted);
    if (length < 1 || length > MAX_NAME_LENGTH) {
      errors.add(new FieldErrorItem("basic.name", "INVALID_LENGTH", "이름은 1자 이상 100자 이하로 입력해 주세요."));
      return null;
    }
    return submitted;
  }

  private String resolveEmail(
      String ticketEmail, String rawSubmitted, List<FieldErrorItem> errors) {
    String submitted = PiiNormalizer.normalizeText(rawSubmitted);
    if (ticketEmail != null) {
      if (submitted == null || !ticketEmail.equalsIgnoreCase(submitted)) {
        errors.add(new FieldErrorItem("basic.email", "MISMATCH", "네이버 인증 정보와 일치하지 않습니다."));
        return null;
      }
      if (codePointLength(ticketEmail) > MAX_EMAIL_LENGTH
          || !EMAIL_PATTERN.matcher(ticketEmail).matches()) {
        errors.add(new FieldErrorItem("basic.email", "INVALID_FORMAT", "올바른 이메일 형식으로 입력해 주세요."));
        return null;
      }
      return ticketEmail;
    }
    if (submitted == null) {
      errors.add(new FieldErrorItem("basic.email", "REQUIRED", "이메일을 입력해 주세요."));
      return null;
    }
    if (codePointLength(submitted) > MAX_EMAIL_LENGTH) {
      errors.add(new FieldErrorItem("basic.email", "INVALID_LENGTH", "이메일은 320자 이하로 입력해 주세요."));
      return null;
    }
    if (!EMAIL_PATTERN.matcher(submitted).matches()) {
      errors.add(new FieldErrorItem("basic.email", "INVALID_FORMAT", "올바른 이메일 형식으로 입력해 주세요."));
      return null;
    }
    return submitted;
  }

  private String resolvePhone(
      String ticketPhone, String rawSubmitted, List<FieldErrorItem> errors) {
    String submitted = PiiNormalizer.normalizePhone(rawSubmitted);
    if (ticketPhone != null) {
      if (submitted == null || !ticketPhone.equals(submitted)) {
        errors.add(new FieldErrorItem("basic.phone", "MISMATCH", "네이버 인증 정보와 일치하지 않습니다."));
        return null;
      }
      if (!PHONE_PATTERN.matcher(ticketPhone).matches()) {
        errors.add(
            new FieldErrorItem("basic.phone", "INVALID_FORMAT", "휴대전화 번호는 숫자 9~11자리로 입력해 주세요."));
        return null;
      }
      return ticketPhone;
    }
    if (submitted == null) {
      errors.add(new FieldErrorItem("basic.phone", "REQUIRED", "휴대전화 번호를 입력해 주세요."));
      return null;
    }
    if (!PHONE_PATTERN.matcher(submitted).matches()) {
      errors.add(
          new FieldErrorItem("basic.phone", "INVALID_FORMAT", "휴대전화 번호는 숫자 9~11자리로 입력해 주세요."));
      return null;
    }
    return submitted;
  }

  private String resolveProfileImageUrl(
      String ticketProfileImageUrl, String rawSubmitted, List<FieldErrorItem> errors) {
    String submitted = PiiNormalizer.normalizeText(rawSubmitted);
    if (ticketProfileImageUrl != null) {
      if (submitted != null && !ticketProfileImageUrl.equals(submitted)) {
        errors.add(
            new FieldErrorItem("basic.profile_image_url", "MISMATCH", "네이버 인증 정보와 일치하지 않습니다."));
        return null;
      }
      return ticketProfileImageUrl;
    }
    if (submitted == null) {
      return null;
    }
    if (!isValidHttpsUrl(submitted)) {
      errors.add(
          new FieldErrorItem(
              "basic.profile_image_url", "INVALID_FORMAT", "프로필 이미지 URL은 https:// 형식이어야 합니다."));
      return null;
    }
    return submitted;
  }

  private String validateNickname(String rawNickname, List<FieldErrorItem> errors) {
    String nickname = PiiNormalizer.normalizeText(rawNickname);
    if (nickname == null) {
      errors.add(new FieldErrorItem("nickname", "REQUIRED", "닉네임을 입력해 주세요."));
      return null;
    }
    int length = codePointLength(nickname);
    if (length < MIN_NICKNAME_LENGTH || length > MAX_NICKNAME_LENGTH) {
      errors.add(new FieldErrorItem("nickname", "INVALID_LENGTH", "닉네임은 2~20자로 입력해 주세요."));
      return null;
    }
    return nickname;
  }

  private boolean isValidHttpsUrl(String url) {
    if (!url.startsWith("https://") || url.length() > MAX_PROFILE_IMAGE_URL_LENGTH) {
      return false;
    }
    try {
      URI parsed = URI.create(url);
      return "https".equalsIgnoreCase(parsed.getScheme())
          && parsed.getHost() != null
          && !parsed.getHost().isBlank();
    } catch (IllegalArgumentException ex) {
      return false;
    }
  }

  private int codePointLength(String value) {
    return value.codePointCount(0, value.length());
  }

  private record ValidatedSignupInput(
      String name,
      String email,
      String phone,
      String profileImageUrl,
      String nickname,
      String regionName) {}

  public record MemberSignupOutcome(
      MemberSignupResponse body, String authJwt, String csrfToken, long maxAgeSeconds) {}
}
