package com.ssafy.market.auth.service;

import com.ssafy.market.auth.domain.SellerProfileRecord;
import com.ssafy.market.auth.domain.UpdateSellerProfileCommand;
import com.ssafy.market.auth.dto.request.SellerProfileUpdateRequest;
import com.ssafy.market.auth.mapper.AuthMemberMapper;
import com.ssafy.market.auth.mapper.SellerProfileMapper;
import com.ssafy.market.common.crypto.PiiCipher;
import com.ssafy.market.common.crypto.PiiNormalizer;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.common.masking.PiiViewMapper;
import com.ssafy.market.common.masking.SellerSelfProfileView;
import com.ssafy.market.common.web.ServerTime;
import com.ssafy.market.meta.domain.ResolvedMemberRegion;
import com.ssafy.market.meta.error.MetaErrorCode;
import com.ssafy.market.meta.service.RegionService;
import java.net.URI;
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
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("!bootstrap")
@RequiredArgsConstructor
public class SellerProfileService {

  private static final int MAX_NAME_LENGTH = 100;
  private static final int MIN_DISPLAY_NAME_LENGTH = 2;
  private static final int MAX_DISPLAY_NAME_LENGTH = 100;
  private static final int MAX_INTRODUCTION_LENGTH = 50;
  private static final int MAX_ADDRESS_LENGTH = 200;
  private static final int MAX_URL_LENGTH = 2048;
  private static final LocalDate MIN_BIRTH_DATE = LocalDate.of(1900, 1, 1);
  private static final ZoneId KOREA_ZONE = ZoneId.of("Asia/Seoul");
  private static final DateTimeFormatter STRICT_DATE_FORMATTER =
      DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);
  private static final Pattern PHONE_PATTERN = Pattern.compile("^[0-9]{9,11}$");
  private static final Pattern POSTAL_CODE_PATTERN = Pattern.compile("^[0-9]{5}$");

  private final SellerProfileMapper sellerProfileMapper;
  private final AuthMemberMapper authMemberMapper;
  private final RegionService regionService;
  private final PiiCipher piiCipher;
  private final PiiViewMapper piiViewMapper;
  private final Clock clock;

  @Transactional(readOnly = true)
  public SellerSelfProfileView getMyProfile(long memberId) {
    SellerProfileRecord record =
        sellerProfileMapper
            .findByMemberId(memberId)
            .orElseThrow(
                () -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND, "업체 프로필을 찾을 수 없습니다."));
    return toView(record);
  }

  @Transactional
  public SellerSelfProfileView updateMyProfile(long memberId, SellerProfileUpdateRequest request) {
    if (request == null || !request.hasAnyField()) {
      throw new ApiException(CommonErrorCode.INVALID_INPUT, "변경할 필드를 하나 이상 입력해 주세요.");
    }

    SellerProfileRecord existing =
        sellerProfileMapper
            .findByMemberId(memberId)
            .orElseThrow(
                () -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND, "업체 프로필을 찾을 수 없습니다."));

    List<FieldErrorItem> errors = new ArrayList<>();

    String legalName =
        request.isLegalNamePresent()
            ? validateLegalName(request.getLegalName(), errors)
            : existing.legalName();

    String newBirthDatePlain = null;
    if (request.isBirthDatePresent()) {
      newBirthDatePlain = validateBirthDate(request.getBirthDate(), errors);
    }

    String displayName =
        request.isDisplayNamePresent()
            ? validateDisplayName(request.getDisplayName(), errors)
            : existing.displayName();

    String storeUrl =
        request.isStoreUrlPresent()
            ? validateStoreUrl(request.getStoreUrl(), errors)
            : existing.storeUrl();

    String introduction =
        request.isIntroductionPresent()
            ? validateIntroduction(request.getIntroduction(), errors)
            : existing.introduction();

    String customerPhone =
        request.isCustomerPhonePresent()
            ? validateCustomerPhone(request.getCustomerPhone(), errors)
            : existing.customerPhone();

    String postalCode =
        request.isPostalCodePresent()
            ? validatePostalCode(request.getPostalCode(), errors)
            : existing.postalCode();

    String newRoadAddressPlain = null;
    if (request.isRoadAddressPresent()) {
      newRoadAddressPlain = validateRoadAddress(request.getRoadAddress(), errors);
    }

    String newDetailAddressPlain = null;
    if (request.isDetailAddressPresent()) {
      newDetailAddressPlain = validateDetailAddress(request.getDetailAddress(), errors);
    }

    boolean addressCoreChanged = request.isPostalCodePresent() || request.isRoadAddressPresent();
    boolean regionInputPresent = request.isRegionCodePresent() || request.isRegionLevelPresent();
    ResolvedMemberRegion resolvedRegion = null;
    ApiException regionMappingException = null;

    if (addressCoreChanged || regionInputPresent) {
      try {
        resolvedRegion =
            regionService.resolveForSellerProfileUpdate(
                request.getRegionCode(), request.getRegionLevel());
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

    if (!errors.isEmpty()) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT, "업체 프로필 입력값을 확인해 주세요.", List.copyOf(errors));
    }
    if (regionMappingException != null) {
      throw regionMappingException;
    }

    String birthDateEnc =
        request.isBirthDatePresent()
            ? piiCipher.encrypt(newBirthDatePlain)
            : existing.birthDateEnc();
    String roadAddressEnc =
        request.isRoadAddressPresent()
            ? piiCipher.encrypt(newRoadAddressPlain)
            : existing.roadAddressEnc();
    String detailAddressEnc =
        request.isDetailAddressPresent()
            ? piiCipher.encrypt(newDetailAddressPlain)
            : existing.detailAddressEnc();

    Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
    LocalDateTime utcNow = LocalDateTime.ofInstant(now, ZoneOffset.UTC);

    UpdateSellerProfileCommand command =
        new UpdateSellerProfileCommand(
            memberId,
            legalName,
            birthDateEnc,
            postalCode,
            roadAddressEnc,
            detailAddressEnc,
            displayName,
            storeUrl,
            introduction,
            customerPhone,
            utcNow);

    int updated = sellerProfileMapper.updateSellerProfile(command);
    if (updated != 1) {
      throw new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND, "업체 프로필을 찾을 수 없습니다.");
    }

    if (resolvedRegion != null) {
      authMemberMapper.updateRegion(memberId, resolvedRegion.memberRegionName());
    }

    SellerProfileRecord updatedRecord =
        new SellerProfileRecord(
            memberId,
            legalName,
            birthDateEnc,
            postalCode,
            roadAddressEnc,
            detailAddressEnc,
            displayName,
            storeUrl,
            introduction,
            customerPhone,
            existing.createdAt(),
            utcNow);
    return toView(updatedRecord);
  }

  private SellerSelfProfileView toView(SellerProfileRecord seller) {
    String createdAtStr = ServerTime.format(seller.createdAt().toInstant(ZoneOffset.UTC));
    String updatedAtStr = ServerTime.format(seller.updatedAt().toInstant(ZoneOffset.UTC));
    return piiViewMapper.toSellerSelfProfile(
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
  }

  private String validateLegalName(String rawLegalName, List<FieldErrorItem> errors) {
    String legalName = PiiNormalizer.normalizeText(rawLegalName);
    if (legalName == null) {
      errors.add(new FieldErrorItem("legal_name", "REQUIRED", "실명(대표자명)을 입력해 주세요."));
      return null;
    }
    if (legalName.contains("*")) {
      errors.add(new FieldErrorItem("legal_name", "INVALID_FORMAT", "마스킹된 이름은 저장할 수 없습니다."));
      return null;
    }
    if (codePointLength(legalName) > MAX_NAME_LENGTH) {
      errors.add(new FieldErrorItem("legal_name", "INVALID_LENGTH", "실명은 1~100자로 입력해 주세요."));
      return null;
    }
    return legalName;
  }

  private String validateBirthDate(String rawBirthDate, List<FieldErrorItem> errors) {
    String birthDate = PiiNormalizer.normalizeText(rawBirthDate);
    if (birthDate == null) {
      return null;
    }
    if (birthDate.contains("*")) {
      errors.add(
          new FieldErrorItem(
              "birth_date", "INVALID_FORMAT", "마스킹된 생년월일은 저장할 수 없습니다. 변경하지 않으려면 필드를 생략해 주세요."));
      return null;
    }
    LocalDate parsed;
    try {
      parsed = LocalDate.parse(birthDate, STRICT_DATE_FORMATTER);
    } catch (DateTimeParseException ex) {
      errors.add(
          new FieldErrorItem("birth_date", "INVALID_FORMAT", "생년월일은 YYYY-MM-DD 형식의 유효한 날짜여야 합니다."));
      return null;
    }
    LocalDate today = LocalDate.now(clock.withZone(KOREA_ZONE));
    if (parsed.isBefore(MIN_BIRTH_DATE) || parsed.isAfter(today)) {
      errors.add(new FieldErrorItem("birth_date", "INVALID_VALUE", "유효한 생년월일 범위가 아닙니다."));
      return null;
    }
    return birthDate;
  }

  private String validateDisplayName(String rawDisplayName, List<FieldErrorItem> errors) {
    String displayName = PiiNormalizer.normalizeText(rawDisplayName);
    if (displayName == null) {
      errors.add(new FieldErrorItem("display_name", "REQUIRED", "스토어명을 입력해 주세요."));
      return null;
    }
    int length = codePointLength(displayName);
    if (length < MIN_DISPLAY_NAME_LENGTH || length > MAX_DISPLAY_NAME_LENGTH) {
      errors.add(new FieldErrorItem("display_name", "INVALID_LENGTH", "스토어명은 2~100자로 입력해 주세요."));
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
      errors.add(new FieldErrorItem("store_url", "INVALID_FORMAT", "스토어 URL은 https:// 형식이어야 합니다."));
      return null;
    }
    return storeUrl;
  }

  private String validateIntroduction(String rawIntroduction, List<FieldErrorItem> errors) {
    String introduction = PiiNormalizer.normalizeText(rawIntroduction);
    if (introduction == null) {
      errors.add(new FieldErrorItem("introduction", "REQUIRED", "스토어 소개를 입력해 주세요."));
      return null;
    }
    if (codePointLength(introduction) > MAX_INTRODUCTION_LENGTH) {
      errors.add(new FieldErrorItem("introduction", "INVALID_LENGTH", "스토어 소개는 1~50자로 입력해 주세요."));
      return null;
    }
    return introduction;
  }

  private String validateCustomerPhone(String rawCustomerPhone, List<FieldErrorItem> errors) {
    String customerPhone = PiiNormalizer.normalizePhone(rawCustomerPhone);
    if (customerPhone == null) {
      errors.add(new FieldErrorItem("customer_phone", "REQUIRED", "고객센터 연락처를 입력해 주세요."));
      return null;
    }
    if (!PHONE_PATTERN.matcher(customerPhone).matches()) {
      errors.add(
          new FieldErrorItem("customer_phone", "INVALID_FORMAT", "고객센터 연락처는 숫자 9~11자리로 입력해 주세요."));
      return null;
    }
    return customerPhone;
  }

  private String validatePostalCode(String rawPostalCode, List<FieldErrorItem> errors) {
    String postalCode = PiiNormalizer.normalizeText(rawPostalCode);
    if (postalCode == null) {
      errors.add(new FieldErrorItem("postal_code", "REQUIRED", "우편번호를 입력해 주세요."));
      return null;
    }
    if (!POSTAL_CODE_PATTERN.matcher(postalCode).matches()) {
      errors.add(new FieldErrorItem("postal_code", "INVALID_FORMAT", "우편번호는 숫자 5자리로 입력해 주세요."));
      return null;
    }
    return postalCode;
  }

  private String validateRoadAddress(String rawRoadAddress, List<FieldErrorItem> errors) {
    String roadAddress = PiiNormalizer.normalizeText(rawRoadAddress);
    if (roadAddress == null) {
      errors.add(new FieldErrorItem("road_address", "REQUIRED", "도로명 주소를 입력해 주세요."));
      return null;
    }
    if (roadAddress.equals("***") || roadAddress.endsWith(" ***")) {
      errors.add(new FieldErrorItem("road_address", "INVALID_FORMAT", "마스킹된 주소는 저장할 수 없습니다."));
      return null;
    }
    if (codePointLength(roadAddress) > MAX_ADDRESS_LENGTH) {
      errors.add(new FieldErrorItem("road_address", "INVALID_LENGTH", "도로명 주소는 200자 이하로 입력해 주세요."));
      return null;
    }
    return roadAddress;
  }

  private String validateDetailAddress(String rawDetailAddress, List<FieldErrorItem> errors) {
    String detailAddress = PiiNormalizer.normalizeText(rawDetailAddress);
    if (detailAddress == null) {
      return null;
    }
    if (detailAddress.equals("***")) {
      errors.add(new FieldErrorItem("detail_address", "INVALID_FORMAT", "마스킹된 상세 주소는 저장할 수 없습니다."));
      return null;
    }
    if (codePointLength(detailAddress) > MAX_ADDRESS_LENGTH) {
      errors.add(
          new FieldErrorItem("detail_address", "INVALID_LENGTH", "상세 주소는 200자 이하로 입력해 주세요."));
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
}
