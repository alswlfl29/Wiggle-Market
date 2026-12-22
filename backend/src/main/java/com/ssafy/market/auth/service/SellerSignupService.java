package com.ssafy.market.auth.service;

import com.ssafy.market.auth.domain.AuthFlow;
import com.ssafy.market.auth.domain.AuthMemberRecord;
import com.ssafy.market.auth.domain.NaverUserProfile;
import com.ssafy.market.auth.domain.NewMemberCommand;
import com.ssafy.market.auth.domain.NewSellerProfileCommand;
import com.ssafy.market.auth.domain.SellerProfileRecord;
import com.ssafy.market.auth.dto.request.MemberSignupBasicRequest;
import com.ssafy.market.auth.dto.request.SellerSignupProfileRequest;
import com.ssafy.market.auth.dto.request.SellerSignupRequest;
import com.ssafy.market.auth.dto.response.SellerSignupResponse;
import com.ssafy.market.auth.security.MemberJwtService;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.auth.security.SignedCsrfService;
import com.ssafy.market.common.crypto.PiiCipher;
import com.ssafy.market.common.crypto.PiiNormalizer;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.common.masking.MemberSelfProfileView;
import com.ssafy.market.common.masking.PiiViewMapper;
import com.ssafy.market.common.masking.SellerSelfProfileView;
import com.ssafy.market.common.web.ServerTime;
import com.ssafy.market.meta.domain.ResolvedMemberRegion;
import com.ssafy.market.meta.error.MetaErrorCode;
import com.ssafy.market.meta.service.RegionService;
import java.net.URI;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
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
public class SellerSignupService {

  private static final int MAX_NAME_LENGTH = 100;
  private static final int MAX_EMAIL_LENGTH = 320;
  private static final int MIN_NICKNAME_LENGTH = 2;
  private static final int MAX_NICKNAME_LENGTH = 20;
  private static final int MIN_DISPLAY_NAME_LENGTH = 2;
  private static final int MAX_DISPLAY_NAME_LENGTH = 100;
  private static final int MAX_INTRODUCTION_LENGTH = 50;
  private static final int MAX_ADDRESS_LENGTH = 200;
  private static final int MAX_URL_LENGTH = 2048;
  private static final int MAX_NICKNAME_GENERATION_ATTEMPTS = 20;
  private static final int MAX_NICKNAME_COLLISION_RETRIES = 5;
  private static final String DEFAULT_NICKNAME_PREFIX = "업체";
  private static final LocalDate MIN_BIRTH_DATE = LocalDate.of(1900, 1, 1);
  private static final ZoneId KOREA_ZONE = ZoneId.of("Asia/Seoul");
  private static final DateTimeFormatter STRICT_DATE_FORMATTER =
      DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);
  private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
  private static final Pattern PHONE_PATTERN = Pattern.compile("^[0-9]{9,11}$");
  private static final Pattern POSTAL_CODE_PATTERN = Pattern.compile("^[0-9]{5}$");

  private final SignupTicketStore signupTicketStore;
  private final RegionService regionService;
  private final MemberAccountWriter memberAccountWriter;
  private final AuthReturnToValidator returnToValidator;
  private final PiiCipher piiCipher;
  private final PiiViewMapper piiViewMapper;
  private final MemberJwtService jwtService;
  private final SignedCsrfService csrfService;
  private final Clock clock;
  private final SecureRandom secureRandom = new SecureRandom();

  public SellerSignupOutcome signupSeller(String signupTicket, SellerSignupRequest request) {
    SignupTicketStore.ConsumedSignupTicket acquired =
        signupTicketStore.acquire(signupTicket, AuthFlow.SELLER);
    boolean completed = false;
    try {
      ValidatedSellerSignupInput validated = validateAndBuildInput(acquired.profile(), request);
      Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
      LocalDateTime utcNow = LocalDateTime.ofInstant(now, ZoneOffset.UTC);

      String birthDateEnc = piiCipher.encrypt(validated.birthDate());
      String roadAddressEnc = piiCipher.encrypt(validated.roadAddress());
      String detailAddressEnc = piiCipher.encrypt(validated.detailAddress());

      MemberAccountWriter.CreatedSellerAccount created =
          createWithUniqueNickname(
              acquired.profile().subject(),
              validated,
              birthDateEnc,
              roadAddressEnc,
              detailAddressEnc,
              utcNow);

      signupTicketStore.complete(signupTicket);
      completed = true;

      AuthMemberRecord member = created.member();
      SellerProfileRecord seller = created.seller();
      String resolvedReturnTo =
          returnToValidator.resolveForRole(MemberRole.SELLER, acquired.returnTo());
      Instant issuedAt = now.truncatedTo(ChronoUnit.SECONDS);
      Instant expiresAt = issuedAt.plus(MemberJwtService.LIFETIME);
      String jwt = jwtService.issue(member.id());
      String csrf = csrfService.issue(jwt);

      MemberSelfProfileView memberView =
          piiViewMapper.toMemberSelfProfile(
              Long.toString(member.id()),
              member.roleCode(),
              member.name(),
              member.email(),
              member.phone(),
              member.nickname(),
              member.profileImageUrl(),
              member.region());
      String createdAtStr = ServerTime.format(seller.createdAt().toInstant(ZoneOffset.UTC));
      String updatedAtStr = ServerTime.format(seller.updatedAt().toInstant(ZoneOffset.UTC));
      SellerSelfProfileView sellerView =
          piiViewMapper.toSellerSelfProfile(
              Long.toString(seller.memberId()),
              seller.displayName(),
              seller.introduction(),
              seller.customerPhone(),
              seller.storeUrl(),
              seller.legalName(),
              seller.birthDateEnc(),
              seller.postalCode(),
              seller.roadAddressEnc(),
              seller.detailAddressEnc(),
              createdAtStr,
              updatedAtStr);

      SellerSignupResponse body =
          new SellerSignupResponse(
              ServerTime.format(expiresAt), memberView, sellerView, resolvedReturnTo);
      return new SellerSignupOutcome(body, jwt, csrf, MemberJwtService.LIFETIME.toSeconds());
    } finally {
      if (!completed) {
        signupTicketStore.release(signupTicket);
      }
    }
  }

  private MemberAccountWriter.CreatedSellerAccount createWithUniqueNickname(
      String naverSubject,
      ValidatedSellerSignupInput validated,
      String birthDateEnc,
      String roadAddressEnc,
      String detailAddressEnc,
      LocalDateTime utcNow) {
    boolean forceSuffix = false;
    for (int attempt = 0; attempt < MAX_NICKNAME_COLLISION_RETRIES; attempt++) {
      String nickname = generateUniqueNickname(validated.displayName(), forceSuffix);
      NewMemberCommand memberCommand =
          new NewMemberCommand(
              naverSubject,
              validated.name(),
              validated.email(),
              validated.phone(),
              nickname,
              validated.profileImageUrl(),
              validated.regionName());
      NewSellerProfileCommand sellerCommand =
          new NewSellerProfileCommand(
              validated.legalName(),
              birthDateEnc,
              validated.postalCode(),
              roadAddressEnc,
              detailAddressEnc,
              validated.displayName(),
              validated.storeUrl(),
              validated.introduction(),
              validated.customerPhone(),
              utcNow,
              utcNow);
      try {
        return memberAccountWriter.createSellerAccount(memberCommand, sellerCommand);
      } catch (MemberAccountWriter.NicknameCollisionException ex) {
        forceSuffix = true;
      }
    }
    throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
  }

  private String generateUniqueNickname(String displayName, boolean forceSuffix) {
    String base =
        truncateCodePoints(displayName.replaceAll("\\s+", " ").trim(), MAX_NICKNAME_LENGTH);
    if (codePointLength(base) < MIN_NICKNAME_LENGTH) {
      base = DEFAULT_NICKNAME_PREFIX;
    }
    if (!forceSuffix && !memberAccountWriter.isNicknameTaken(base)) {
      return base;
    }
    for (int i = 0; i < MAX_NICKNAME_GENERATION_ATTEMPTS; i++) {
      String suffix = Integer.toString(1000 + secureRandom.nextInt(9000));
      String prefix = truncateCodePoints(base, MAX_NICKNAME_LENGTH - suffix.length()).trim();
      if (prefix.isEmpty()) {
        prefix = DEFAULT_NICKNAME_PREFIX;
      }
      String candidate = prefix + suffix;
      if (codePointLength(candidate) >= MIN_NICKNAME_LENGTH
          && codePointLength(candidate) <= MAX_NICKNAME_LENGTH
          && !memberAccountWriter.isNicknameTaken(candidate)) {
        return candidate;
      }
    }
    throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
  }

  private ValidatedSellerSignupInput validateAndBuildInput(
      NaverUserProfile ticketProfile, SellerSignupRequest request) {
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

    SellerSignupProfileRequest seller = request.seller();
    String legalName = null;
    String birthDate = null;
    String displayName = null;
    String storeUrl = null;
    String introduction = null;
    String customerPhone = null;
    String postalCode = null;
    String roadAddress = null;
    String detailAddress = null;
    ResolvedMemberRegion resolvedRegion = null;
    ApiException regionMappingException = null;

    if (seller == null) {
      errors.add(new FieldErrorItem("seller", "REQUIRED", "업체 정보는 필수입니다."));
    } else {
      legalName = validateLegalName(seller.legalName(), errors);
      birthDate = validateBirthDate(seller.birthDate(), errors);
      displayName = validateDisplayName(seller.displayName(), errors);
      storeUrl = validateStoreUrl(seller.storeUrl(), errors);
      introduction = validateIntroduction(seller.introduction(), errors);
      customerPhone = validateCustomerPhone(seller.customerPhone(), errors);
      postalCode = validatePostalCode(seller.postalCode(), errors);
      roadAddress = validateRoadAddress(seller.roadAddress(), errors);
      detailAddress = validateDetailAddress(seller.detailAddress(), errors);

      try {
        resolvedRegion =
            regionService.resolveForSellerRegistration(seller.regionCode(), seller.regionLevel());
      } catch (ApiException ex) {
        if (ex.errorCode() == CommonErrorCode.INVALID_INPUT && !ex.fields().isEmpty()) {
          errors.addAll(ex.fields());
        } else if (ex.errorCode() == MetaErrorCode.REGION_MAPPING_FAILED) {
          regionMappingException = ex;
        } else {
          throw ex;
        }
      }
    }

    if (!Boolean.TRUE.equals(request.termsAgreed())) {
      errors.add(new FieldErrorItem("terms_agreed", "REQUIRED", "이용약관 동의는 필수입니다."));
    }
    if (!Boolean.TRUE.equals(request.privacyAgreed())) {
      errors.add(new FieldErrorItem("privacy_agreed", "REQUIRED", "개인정보 수집 및 이용 동의는 필수입니다."));
    }

    if (!errors.isEmpty()) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT, "가입 입력값을 확인해 주세요.", List.copyOf(errors));
    }
    if (regionMappingException != null) {
      throw regionMappingException;
    }

    return new ValidatedSellerSignupInput(
        name,
        email,
        phone,
        profileImageUrl,
        legalName,
        birthDate,
        displayName,
        storeUrl,
        introduction,
        customerPhone,
        postalCode,
        roadAddress,
        detailAddress,
        resolvedRegion.memberRegionName());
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

  private String validateLegalName(String rawLegalName, List<FieldErrorItem> errors) {
    String legalName = PiiNormalizer.normalizeText(rawLegalName);
    if (legalName == null) {
      errors.add(new FieldErrorItem("seller.legal_name", "REQUIRED", "실명(대표자명)을 입력해 주세요."));
      return null;
    }
    if (codePointLength(legalName) > MAX_NAME_LENGTH) {
      errors.add(new FieldErrorItem("seller.legal_name", "INVALID_LENGTH", "실명은 1~100자로 입력해 주세요."));
      return null;
    }
    return legalName;
  }

  private String validateBirthDate(String rawBirthDate, List<FieldErrorItem> errors) {
    String birthDate = PiiNormalizer.normalizeText(rawBirthDate);
    if (birthDate == null) {
      return null;
    }
    LocalDate parsed;
    try {
      parsed = LocalDate.parse(birthDate, STRICT_DATE_FORMATTER);
    } catch (DateTimeParseException ex) {
      errors.add(
          new FieldErrorItem(
              "seller.birth_date", "INVALID_FORMAT", "생년월일은 YYYY-MM-DD 형식의 유효한 날짜여야 합니다."));
      return null;
    }
    LocalDate today = LocalDate.now(clock.withZone(KOREA_ZONE));
    if (parsed.isBefore(MIN_BIRTH_DATE) || parsed.isAfter(today)) {
      errors.add(new FieldErrorItem("seller.birth_date", "INVALID_VALUE", "유효한 생년월일 범위가 아닙니다."));
      return null;
    }
    return birthDate;
  }

  private String validateDisplayName(String rawDisplayName, List<FieldErrorItem> errors) {
    String displayName = PiiNormalizer.normalizeText(rawDisplayName);
    if (displayName == null) {
      errors.add(new FieldErrorItem("seller.display_name", "REQUIRED", "스토어명을 입력해 주세요."));
      return null;
    }
    int length = codePointLength(displayName);
    if (length < MIN_DISPLAY_NAME_LENGTH || length > MAX_DISPLAY_NAME_LENGTH) {
      errors.add(
          new FieldErrorItem("seller.display_name", "INVALID_LENGTH", "스토어명은 2~100자로 입력해 주세요."));
      return null;
    }
    return displayName;
  }

  private String validateStoreUrl(String rawStoreUrl, List<FieldErrorItem> errors) {
    String storeUrl = PiiNormalizer.normalizeText(rawStoreUrl);
    if (storeUrl == null) {
      return null;
    }
    if (!isValidHttpsUrl(storeUrl)) {
      errors.add(
          new FieldErrorItem("seller.store_url", "INVALID_FORMAT", "스토어 URL은 https:// 형식이어야 합니다."));
      return null;
    }
    return storeUrl;
  }

  private String validateIntroduction(String rawIntroduction, List<FieldErrorItem> errors) {
    String introduction = PiiNormalizer.normalizeText(rawIntroduction);
    if (introduction == null) {
      errors.add(new FieldErrorItem("seller.introduction", "REQUIRED", "스토어 소개를 입력해 주세요."));
      return null;
    }
    if (codePointLength(introduction) > MAX_INTRODUCTION_LENGTH) {
      errors.add(
          new FieldErrorItem("seller.introduction", "INVALID_LENGTH", "스토어 소개는 1~50자로 입력해 주세요."));
      return null;
    }
    return introduction;
  }

  private String validateCustomerPhone(String rawCustomerPhone, List<FieldErrorItem> errors) {
    String customerPhone = PiiNormalizer.normalizePhone(rawCustomerPhone);
    if (customerPhone == null) {
      errors.add(new FieldErrorItem("seller.customer_phone", "REQUIRED", "고객센터 연락처를 입력해 주세요."));
      return null;
    }
    if (!PHONE_PATTERN.matcher(customerPhone).matches()) {
      errors.add(
          new FieldErrorItem(
              "seller.customer_phone", "INVALID_FORMAT", "고객센터 연락처는 숫자 9~11자리로 입력해 주세요."));
      return null;
    }
    return customerPhone;
  }

  private String validatePostalCode(String rawPostalCode, List<FieldErrorItem> errors) {
    String postalCode = PiiNormalizer.normalizeText(rawPostalCode);
    if (postalCode == null) {
      errors.add(new FieldErrorItem("seller.postal_code", "REQUIRED", "우편번호를 입력해 주세요."));
      return null;
    }
    if (!POSTAL_CODE_PATTERN.matcher(postalCode).matches()) {
      errors.add(
          new FieldErrorItem("seller.postal_code", "INVALID_FORMAT", "우편번호는 숫자 5자리로 입력해 주세요."));
      return null;
    }
    return postalCode;
  }

  private String validateRoadAddress(String rawRoadAddress, List<FieldErrorItem> errors) {
    String roadAddress = PiiNormalizer.normalizeText(rawRoadAddress);
    if (roadAddress == null) {
      errors.add(new FieldErrorItem("seller.road_address", "REQUIRED", "도로명 주소를 입력해 주세요."));
      return null;
    }
    if (codePointLength(roadAddress) > MAX_ADDRESS_LENGTH) {
      errors.add(
          new FieldErrorItem("seller.road_address", "INVALID_LENGTH", "도로명 주소는 200자 이하로 입력해 주세요."));
      return null;
    }
    return roadAddress;
  }

  private String validateDetailAddress(String rawDetailAddress, List<FieldErrorItem> errors) {
    String detailAddress = PiiNormalizer.normalizeText(rawDetailAddress);
    if (detailAddress == null) {
      return null;
    }
    if (codePointLength(detailAddress) > MAX_ADDRESS_LENGTH) {
      errors.add(
          new FieldErrorItem(
              "seller.detail_address", "INVALID_LENGTH", "상세 주소는 200자 이하로 입력해 주세요."));
      return null;
    }
    return detailAddress;
  }

  private boolean isValidHttpsUrl(String url) {
    if (!url.startsWith("https://") || url.length() > MAX_URL_LENGTH) {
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

  private String truncateCodePoints(String value, int maxCodePoints) {
    if (value == null || maxCodePoints <= 0) {
      return "";
    }
    int length = codePointLength(value);
    if (length <= maxCodePoints) {
      return value;
    }
    int endIndex = value.offsetByCodePoints(0, maxCodePoints);
    return value.substring(0, endIndex);
  }

  private record ValidatedSellerSignupInput(
      String name,
      String email,
      String phone,
      String profileImageUrl,
      String legalName,
      String birthDate,
      String displayName,
      String storeUrl,
      String introduction,
      String customerPhone,
      String postalCode,
      String roadAddress,
      String detailAddress,
      String regionName) {}

  public record SellerSignupOutcome(
      SellerSignupResponse body, String authJwt, String csrfToken, long maxAgeSeconds) {}
}
