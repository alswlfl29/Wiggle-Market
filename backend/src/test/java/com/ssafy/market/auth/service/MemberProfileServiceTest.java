package com.ssafy.market.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.market.auth.domain.AuthMemberRecord;
import com.ssafy.market.auth.dto.request.MemberProfileUpdateRequest;
import com.ssafy.market.auth.error.AuthErrorCode;
import com.ssafy.market.auth.mapper.AuthMemberMapper;
import com.ssafy.market.common.crypto.PiiCipher;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.masking.MemberSelfProfileView;
import com.ssafy.market.common.masking.PiiViewMapper;
import com.ssafy.market.meta.domain.ResolvedMemberRegion;
import com.ssafy.market.meta.service.RegionService;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DuplicateKeyException;

class MemberProfileServiceTest {

  private AuthMemberMapper authMemberMapper;
  private MemberProfileService memberProfileService;
  private RegionService regionService;

  @BeforeEach
  void setUp() {
    authMemberMapper = mock(AuthMemberMapper.class);
    regionService = mock(RegionService.class);
    memberProfileService =
        new MemberProfileService(
            authMemberMapper, new PiiViewMapper(mock(PiiCipher.class)), regionService);
  }

  @Test
  void returnsCurrentDbProfileWithMaskedPhoneAndRegionString() {
    when(authMemberMapper.findById(7L))
        .thenReturn(
            Optional.of(
                new AuthMemberRecord(
                    7L,
                    "SELLER",
                    "김판매",
                    "seller@example.com",
                    "01012345678",
                    "꼬물상점",
                    "https://example.com/p.png",
                    "역삼동")));

    MemberSelfProfileView view = memberProfileService.getMyProfile(7L);

    assertThat(view.id()).isEqualTo("7");
    assertThat(view.role()).isEqualTo("SELLER");
    assertThat(view.name()).isEqualTo("김판매");
    assertThat(view.email()).isEqualTo("seller@example.com");
    assertThat(view.phone()).isEqualTo("010-****-5678");
    assertThat(view.nickname()).isEqualTo("꼬물상점");
    assertThat(view.profileImageUrl()).isEqualTo("https://example.com/p.png");
    assertThat(view.region()).isEqualTo("역삼동");
  }

  @Test
  void throwsUnauthenticatedWhenMemberMissing() {
    when(authMemberMapper.findById(999L)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> memberProfileService.getMyProfile(999L))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.UNAUTHENTICATED);
  }

  private void currentMember(String role) {
    when(authMemberMapper.findById(7L))
        .thenReturn(
            Optional.of(
                new AuthMemberRecord(
                    7L, role, "김예시", "member@example.com", "01012345678", "현재이름", null, "역삼동")));
  }

  @ParameterizedTest
  @ValueSource(strings = {"가나", "가나다라마바사아자차카타파하거너더러머버", "user_123", "현재이름"})
  void acceptsValidNicknameAndCurrentValue(String nickname) {
    currentMember("MEMBER");
    MemberProfileUpdateRequest request = new MemberProfileUpdateRequest();
    request.setNickname(nickname);
    memberProfileService.updateMyProfile(7L, request);
    verify(authMemberMapper).updateProfile(7L, nickname, null);
    verify(regionService, never()).resolveForMemberRegistration(any(), any());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "가",
        "가가가가가가가가가가가가가가가가가가가가가",
        "1234",
        "01012345678",
        "bad-name",
        "이름 공백",
        "😀친구",
        " 이름",
        "이름 "
      })
  void rejectsInvalidNicknamesWithoutWriting(String nickname) {
    currentMember("MEMBER");
    MemberProfileUpdateRequest request = new MemberProfileUpdateRequest();
    request.setNickname(nickname);
    assertThatThrownBy(() -> memberProfileService.updateMyProfile(7L, request))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.INVALID_INPUT);
    verify(authMemberMapper, never()).updateProfile(anyLong(), any(), any());
  }

  @Test
  void rejectsEmptyAndExplicitNullAndIncompleteRegion() {
    currentMember("MEMBER");
    MemberProfileUpdateRequest request = new MemberProfileUpdateRequest();
    assertThatThrownBy(() -> memberProfileService.updateMyProfile(7L, request))
        .isInstanceOf(ApiException.class);
    request.setNickname(null);
    assertThatThrownBy(() -> memberProfileService.updateMyProfile(7L, request))
        .isInstanceOf(ApiException.class);
    MemberProfileUpdateRequest region = new MemberProfileUpdateRequest();
    region.setRegionCode("bad");
    when(regionService.resolveForMemberRegistration("bad", null))
        .thenThrow(new ApiException(CommonErrorCode.INVALID_INPUT));
    assertThatThrownBy(() -> memberProfileService.updateMyProfile(7L, region))
        .isInstanceOf(ApiException.class);
    verify(authMemberMapper, never()).updateProfile(anyLong(), any(), any());
  }

  @Test
  void regionOnlyUpdatesMemberRegionWithoutRewritingNickname() {
    currentMember("MEMBER");
    MemberProfileUpdateRequest request = new MemberProfileUpdateRequest();
    request.setRegionCode("1168010100");
    request.setRegionLevel("DONG");
    when(regionService.resolveForMemberRegistration("1168010100", "DONG"))
        .thenReturn(new ResolvedMemberRegion(11L, "새동"));
    memberProfileService.updateMyProfile(7L, request);
    verify(authMemberMapper).updateProfile(7L, null, "새동");
  }

  @Test
  void returnsUpdatedProfileForCombinedPatch() {
    AuthMemberRecord before =
        new AuthMemberRecord(
            7L, "MEMBER", "김예시", "member@example.com", "01012345678", "현재이름", null, "역삼동");
    AuthMemberRecord after =
        new AuthMemberRecord(
            7L, "MEMBER", "김예시", "member@example.com", "01012345678", "새이름", null, "새동");
    when(authMemberMapper.findById(7L)).thenReturn(Optional.of(before), Optional.of(after));
    when(regionService.resolveForMemberRegistration("code", "DONG"))
        .thenReturn(new ResolvedMemberRegion(11L, "새동"));
    MemberProfileUpdateRequest request = new MemberProfileUpdateRequest();
    request.setNickname("새이름");
    request.setRegionCode("code");
    request.setRegionLevel("DONG");
    MemberSelfProfileView result = memberProfileService.updateMyProfile(7L, request);
    assertThat(result.nickname()).isEqualTo("새이름");
    assertThat(result.region()).isEqualTo("새동");
    assertThat(result.phone()).isEqualTo("010-****-5678");
    verify(authMemberMapper).updateProfile(7L, "새이름", "새동");
  }

  @Test
  void mapsExistingAndConcurrentNicknameCollisionTo409() {
    currentMember("MEMBER");
    MemberProfileUpdateRequest request = new MemberProfileUpdateRequest();
    request.setNickname("사용중");
    when(authMemberMapper.existsByNicknameExcludingMember("사용중", 7L)).thenReturn(true);
    assertThatThrownBy(() -> memberProfileService.updateMyProfile(7L, request))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(AuthErrorCode.DUPLICATE_NICKNAME);
    when(authMemberMapper.existsByNicknameExcludingMember("사용중", 7L)).thenReturn(false);
    when(authMemberMapper.updateProfile(7L, "사용중", null))
        .thenThrow(new DuplicateKeyException("collision"));
    assertThatThrownBy(() -> memberProfileService.updateMyProfile(7L, request))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(AuthErrorCode.DUPLICATE_NICKNAME);
  }

  @ParameterizedTest
  @ValueSource(strings = {"SELLER", "ADMIN"})
  void deniesNonMemberRole(String role) {
    currentMember(role);
    MemberProfileUpdateRequest request = new MemberProfileUpdateRequest();
    request.setNickname("새이름");
    assertThatThrownBy(() -> memberProfileService.updateMyProfile(7L, request))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.FORBIDDEN);
    verify(authMemberMapper, never()).updateProfile(anyLong(), any(), any());
  }
}
