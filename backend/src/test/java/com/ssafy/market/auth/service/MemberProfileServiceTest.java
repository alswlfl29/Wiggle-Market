package com.ssafy.market.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ssafy.market.auth.domain.AuthMemberRecord;
import com.ssafy.market.auth.mapper.AuthMemberMapper;
import com.ssafy.market.common.crypto.PiiCipher;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.masking.MemberSelfProfileView;
import com.ssafy.market.common.masking.PiiViewMapper;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MemberProfileServiceTest {

  private AuthMemberMapper authMemberMapper;
  private MemberProfileService memberProfileService;

  @BeforeEach
  void setUp() {
    authMemberMapper = mock(AuthMemberMapper.class);
    memberProfileService =
        new MemberProfileService(authMemberMapper, new PiiViewMapper(mock(PiiCipher.class)));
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
}
