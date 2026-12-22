package com.ssafy.market.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.market.auth.domain.SellerProfileRecord;
import com.ssafy.market.auth.domain.UpdateSellerProfileCommand;
import com.ssafy.market.auth.dto.request.SellerProfileUpdateRequest;
import com.ssafy.market.auth.mapper.AuthMemberMapper;
import com.ssafy.market.auth.mapper.SellerProfileMapper;
import com.ssafy.market.common.crypto.AesGcmPiiCipher;
import com.ssafy.market.common.crypto.PiiCipher;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.common.masking.PiiViewMapper;
import com.ssafy.market.common.masking.SellerSelfProfileView;
import com.ssafy.market.meta.domain.ResolvedMemberRegion;
import com.ssafy.market.meta.error.MetaErrorCode;
import com.ssafy.market.meta.service.RegionService;
import java.lang.reflect.Method;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.annotation.Transactional;

class SellerProfileServiceTest {

  private static final long MEMBER_ID = 20L;
  private static final Instant CREATED_AT = Instant.parse("2026-12-14T01:00:00Z");
  private static final Instant NOW = Instant.parse("2026-12-22T05:30:00Z");
  private static final String KEY_32B =
      Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());

  private SellerProfileMapper sellerProfileMapper;
  private AuthMemberMapper authMemberMapper;
  private RegionService regionService;
  private PiiCipher piiCipher;
  private SellerProfileService sellerProfileService;
  private SellerProfileRecord existingRecord;

  @BeforeEach
  void setUp() {
    sellerProfileMapper = mock(SellerProfileMapper.class);
    authMemberMapper = mock(AuthMemberMapper.class);
    regionService = mock(RegionService.class);
    piiCipher = new AesGcmPiiCipher(KEY_32B, true);
    PiiViewMapper piiViewMapper = new PiiViewMapper(piiCipher);
    AuthTokenStoresTest.StepClock clock = new AuthTokenStoresTest.StepClock(NOW);

    sellerProfileService =
        new SellerProfileService(
            sellerProfileMapper, authMemberMapper, regionService, piiCipher, piiViewMapper, clock);

    existingRecord =
        new SellerProfileRecord(
            MEMBER_ID,
            "이예시",
            piiCipher.encrypt("1990-05-12"),
            "06236",
            piiCipher.encrypt("서울특별시 강남구 테헤란로 100"),
            piiCipher.encrypt("2층"),
            "꼬물 장난감 상점",
            "https://example.com/store/20",
            "아이의 즐거운 놀이를 위한 장난감 상점입니다.",
            "0212345678",
            LocalDateTime.ofInstant(CREATED_AT, ZoneOffset.UTC),
            LocalDateTime.ofInstant(CREATED_AT, ZoneOffset.UTC));

    when(sellerProfileMapper.findByMemberId(MEMBER_ID)).thenReturn(Optional.of(existingRecord));
    when(sellerProfileMapper.updateSellerProfile(any(UpdateSellerProfileCommand.class)))
        .thenReturn(1);
    when(authMemberMapper.updateRegion(anyLong(), anyString())).thenReturn(1);
  }

  @Test
  void getMyProfileReturnsMaskedBirthDateAndDecryptedAddresses() {
    SellerSelfProfileView view = sellerProfileService.getMyProfile(MEMBER_ID);

    assertThat(view.id()).isEqualTo("20");
    assertThat(view.displayName()).isEqualTo("꼬물 장난감 상점");
    assertThat(view.introduction()).isEqualTo("아이의 즐거운 놀이를 위한 장난감 상점입니다.");
    assertThat(view.customerPhone()).isEqualTo("0212345678");
    assertThat(view.storeUrl()).isEqualTo("https://example.com/store/20");
    assertThat(view.legalName()).isEqualTo("이예시");
    assertThat(view.birthDateMasked()).isEqualTo("1990-**-**");
    assertThat(view.postalCode()).isEqualTo("06236");
    assertThat(view.roadAddress()).isEqualTo("서울특별시 강남구 테헤란로 100");
    assertThat(view.detailAddress()).isEqualTo("2층");
    assertThat(view.createdAt()).isEqualTo("2026-12-14T01:00:00.000000Z");
    assertThat(view.updatedAt()).isEqualTo("2026-12-14T01:00:00.000000Z");
  }

  @Test
  void getMyProfileThrows404WhenSellerProfileMissing() {
    when(sellerProfileMapper.findByMemberId(999L)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> sellerProfileService.getMyProfile(999L))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND);
  }

  @Test
  void patchStoreFieldsPreservesSensitiveFieldsWithoutRegionUpdate() {
    SellerProfileUpdateRequest request = new SellerProfileUpdateRequest();
    request.setDisplayName("꼬물 베이비 스토어");
    request.setIntroduction("안전한 유아용품을 판매합니다.");
    request.setCustomerPhone("02-9876-5432");

    SellerSelfProfileView view = sellerProfileService.updateMyProfile(MEMBER_ID, request);

    assertThat(view.displayName()).isEqualTo("꼬물 베이비 스토어");
    assertThat(view.introduction()).isEqualTo("안전한 유아용품을 판매합니다.");
    assertThat(view.customerPhone()).isEqualTo("0298765432");
    assertThat(view.birthDateMasked()).isEqualTo("1990-**-**");
    assertThat(view.roadAddress()).isEqualTo("서울특별시 강남구 테헤란로 100");
    assertThat(view.detailAddress()).isEqualTo("2층");
    assertThat(view.updatedAt()).isEqualTo("2026-12-22T05:30:00.000000Z");

    ArgumentCaptor<UpdateSellerProfileCommand> captor =
        ArgumentCaptor.forClass(UpdateSellerProfileCommand.class);
    verify(sellerProfileMapper).updateSellerProfile(captor.capture());
    UpdateSellerProfileCommand saved = captor.getValue();
    assertThat(saved.birthDateEnc()).isEqualTo(existingRecord.birthDateEnc());
    assertThat(saved.roadAddressEnc()).isEqualTo(existingRecord.roadAddressEnc());
    assertThat(saved.detailAddressEnc()).isEqualTo(existingRecord.detailAddressEnc());
    verify(authMemberMapper, never()).updateRegion(anyLong(), anyString());
    verify(regionService, never()).resolveForSellerProfileUpdate(any(), any());
  }

  @Test
  void patchNullableFieldsAllowExplicitNullRemoval() {
    SellerProfileUpdateRequest request = new SellerProfileUpdateRequest();
    request.setBirthDate(null);
    request.setStoreUrl(null);
    request.setDetailAddress(null);

    SellerSelfProfileView view = sellerProfileService.updateMyProfile(MEMBER_ID, request);

    assertThat(view.birthDateMasked()).isNull();
    assertThat(view.storeUrl()).isNull();
    assertThat(view.detailAddress()).isNull();
    assertThat(view.legalName()).isEqualTo("이예시");
    assertThat(view.roadAddress()).isEqualTo("서울특별시 강남구 테헤란로 100");

    ArgumentCaptor<UpdateSellerProfileCommand> captor =
        ArgumentCaptor.forClass(UpdateSellerProfileCommand.class);
    verify(sellerProfileMapper).updateSellerProfile(captor.capture());
    assertThat(captor.getValue().birthDateEnc()).isNull();
    assertThat(captor.getValue().storeUrl()).isNull();
    assertThat(captor.getValue().detailAddressEnc()).isNull();
  }

  @Test
  void patchAddressRequiresRegionAndAtomicallyUpdatesMemberRegion() throws NoSuchMethodException {
    Method txMethod =
        SellerProfileService.class.getMethod(
            "updateMyProfile", long.class, SellerProfileUpdateRequest.class);
    assertThat(txMethod.isAnnotationPresent(Transactional.class)).isTrue();

    when(regionService.resolveForSellerProfileUpdate("1165010800", "DONG"))
        .thenReturn(new ResolvedMemberRegion(22L, "서초동"));

    SellerProfileUpdateRequest request = new SellerProfileUpdateRequest();
    request.setPostalCode("06611");
    request.setRoadAddress("서울특별시 서초구 서초대로 300");
    request.setDetailAddress("5층 501호");
    request.setRegionCode("1165010800");
    request.setRegionLevel("DONG");

    SellerSelfProfileView view = sellerProfileService.updateMyProfile(MEMBER_ID, request);

    assertThat(view.postalCode()).isEqualTo("06611");
    assertThat(view.roadAddress()).isEqualTo("서울특별시 서초구 서초대로 300");
    assertThat(view.detailAddress()).isEqualTo("5층 501호");

    ArgumentCaptor<UpdateSellerProfileCommand> captor =
        ArgumentCaptor.forClass(UpdateSellerProfileCommand.class);
    verify(sellerProfileMapper).updateSellerProfile(captor.capture());
    assertThat(piiCipher.decrypt(captor.getValue().roadAddressEnc()))
        .isEqualTo("서울특별시 서초구 서초대로 300");
    assertThat(piiCipher.decrypt(captor.getValue().detailAddressEnc())).isEqualTo("5층 501호");
    verify(authMemberMapper).updateRegion(MEMBER_ID, "서초동");
  }

  @Test
  void patchAddressWithoutRegionReturns400AndPreservesExistingData() {
    when(regionService.resolveForSellerProfileUpdate(null, null))
        .thenThrow(
            new ApiException(
                CommonErrorCode.INVALID_INPUT,
                "지역 입력값을 확인해 주세요.",
                List.of(
                    new FieldErrorItem("region_code", "REQUIRED", "지역 코드는 필수입니다."),
                    new FieldErrorItem("region_level", "REQUIRED", "지역 단계는 필수입니다."))));

    SellerProfileUpdateRequest request = new SellerProfileUpdateRequest();
    request.setRoadAddress("서울특별시 서초구 서초대로 300");

    assertThatThrownBy(() -> sellerProfileService.updateMyProfile(MEMBER_ID, request))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields())
              .extracting(FieldErrorItem::field)
              .containsExactly("region_code", "region_level");
        });

    verify(sellerProfileMapper, never()).updateSellerProfile(any());
    verify(authMemberMapper, never()).updateRegion(anyLong(), anyString());
  }

  @Test
  void patchWithUnmappedRegionReturns422AndPreservesExistingData() {
    when(regionService.resolveForSellerProfileUpdate("9999999999", "DONG"))
        .thenThrow(
            new ApiException(
                MetaErrorCode.REGION_MAPPING_FAILED,
                MetaErrorCode.REGION_MAPPING_FAILED.defaultMessage(),
                List.of(new FieldErrorItem("region_code", "REGION_MAPPING_FAILED", "미등록 지역 코드"))));

    SellerProfileUpdateRequest request = new SellerProfileUpdateRequest();
    request.setPostalCode("06611");
    request.setRoadAddress("서울특별시 서초구 서초대로 300");
    request.setRegionCode("9999999999");
    request.setRegionLevel("DONG");

    assertThatThrownBy(() -> sellerProfileService.updateMyProfile(MEMBER_ID, request))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(MetaErrorCode.REGION_MAPPING_FAILED);
          assertThat(apiEx.fields())
              .extracting(FieldErrorItem::field)
              .containsExactly("region_code");
        });

    verify(sellerProfileMapper, never()).updateSellerProfile(any());
    verify(authMemberMapper, never()).updateRegion(anyLong(), anyString());
  }

  @Test
  void patchRejectsMaskedValuesAndPreservesExistingData() {
    when(regionService.resolveForSellerProfileUpdate("1168010100", "DONG"))
        .thenReturn(new ResolvedMemberRegion(11L, "역삼동"));

    SellerProfileUpdateRequest request = new SellerProfileUpdateRequest();
    request.setLegalName("이*시");
    request.setBirthDate("1990-**-**");
    request.setRoadAddress("서울특별시 강남구 테헤란로 ***");
    request.setDetailAddress("***");
    request.setRegionCode("1168010100");
    request.setRegionLevel("DONG");

    assertThatThrownBy(() -> sellerProfileService.updateMyProfile(MEMBER_ID, request))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields())
              .extracting(FieldErrorItem::field)
              .containsExactlyInAnyOrder(
                  "legal_name", "birth_date", "road_address", "detail_address");
        });

    verify(sellerProfileMapper, never()).updateSellerProfile(any());
    verify(authMemberMapper, never()).updateRegion(anyLong(), anyString());
  }

  @Test
  void patchRejectsEmptyBodyNullNonNullableFieldsAndInvalidFormats() {
    assertThatThrownBy(() -> sellerProfileService.updateMyProfile(MEMBER_ID, null))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.INVALID_INPUT);

    assertThatThrownBy(
            () -> sellerProfileService.updateMyProfile(MEMBER_ID, new SellerProfileUpdateRequest()))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.INVALID_INPUT);

    when(regionService.resolveForSellerProfileUpdate("1168010100", "DONG"))
        .thenReturn(new ResolvedMemberRegion(11L, "역삼동"));

    SellerProfileUpdateRequest invalid = new SellerProfileUpdateRequest();
    invalid.setLegalName(null);
    invalid.setBirthDate("2099-01-01");
    invalid.setDisplayName("가");
    invalid.setStoreUrl("http://insecure.example.com");
    invalid.setIntroduction("a".repeat(51));
    invalid.setCustomerPhone("1234");
    invalid.setPostalCode("123");
    invalid.setRoadAddress("   ");
    invalid.setRegionCode("1168010100");
    invalid.setRegionLevel("DONG");

    assertThatThrownBy(() -> sellerProfileService.updateMyProfile(MEMBER_ID, invalid))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields())
              .extracting(FieldErrorItem::field)
              .containsExactlyInAnyOrder(
                  "legal_name",
                  "birth_date",
                  "display_name",
                  "store_url",
                  "introduction",
                  "customer_phone",
                  "postal_code",
                  "road_address");
        });

    verify(sellerProfileMapper, never()).updateSellerProfile(any());
    verify(authMemberMapper, never()).updateRegion(anyLong(), anyString());
  }
}
