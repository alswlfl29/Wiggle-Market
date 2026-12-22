package com.ssafy.market.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.market.auth.domain.AuthFlow;
import com.ssafy.market.auth.domain.NaverUserProfile;
import com.ssafy.market.auth.domain.NewMemberCommand;
import com.ssafy.market.auth.domain.NewSellerProfileCommand;
import com.ssafy.market.auth.dto.request.MemberSignupBasicRequest;
import com.ssafy.market.auth.dto.request.SellerSignupProfileRequest;
import com.ssafy.market.auth.dto.request.SellerSignupRequest;
import com.ssafy.market.auth.error.AuthErrorCode;
import com.ssafy.market.auth.mapper.AuthMemberMapper;
import com.ssafy.market.auth.mapper.SellerProfileMapper;
import com.ssafy.market.auth.security.MemberJwtService;
import com.ssafy.market.auth.security.MemberRoleMapper;
import com.ssafy.market.auth.security.SignedCsrfService;
import com.ssafy.market.common.crypto.AesGcmPiiCipher;
import com.ssafy.market.common.crypto.PiiCipher;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.common.masking.PiiViewMapper;
import com.ssafy.market.meta.domain.ResolvedMemberRegion;
import com.ssafy.market.meta.error.MetaErrorCode;
import com.ssafy.market.meta.service.RegionService;
import java.lang.reflect.Method;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.annotation.Transactional;

class SellerSignupServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-22T01:00:00Z");
  private static final String KEY_32B =
      Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());

  private AuthTokenStoresTest.StepClock clock;
  private SignupTicketStore ticketStore;
  private AuthMemberMapper authMemberMapper;
  private MemberRoleMapper memberRoleMapper;
  private SellerProfileMapper sellerProfileMapper;
  private RegionService regionService;
  private PiiCipher piiCipher;
  private MemberJwtService jwtService;
  private SignedCsrfService csrfService;
  private MemberAccountWriter accountWriter;
  private SellerSignupService signupService;

  @BeforeEach
  void setUp() {
    clock = new AuthTokenStoresTest.StepClock(NOW);
    ticketStore = new SignupTicketStore(clock);
    authMemberMapper = mock(AuthMemberMapper.class);
    memberRoleMapper = mock(MemberRoleMapper.class);
    sellerProfileMapper = mock(SellerProfileMapper.class);
    regionService = mock(RegionService.class);
    piiCipher = new AesGcmPiiCipher(KEY_32B, true);
    jwtService = new MemberJwtService(KEY_32B, clock);
    csrfService = new SignedCsrfService(jwtService);
    accountWriter =
        new MemberAccountWriter(authMemberMapper, memberRoleMapper, sellerProfileMapper);
    PiiViewMapper piiViewMapper = new PiiViewMapper(piiCipher);

    signupService =
        new SellerSignupService(
            ticketStore,
            regionService,
            accountWriter,
            new AuthReturnToValidator(),
            piiCipher,
            piiViewMapper,
            jwtService,
            csrfService,
            clock);

    when(regionService.resolveForSellerRegistration("1168010100", "DONG"))
        .thenReturn(new ResolvedMemberRegion(11L, "역삼동"));
    AtomicLong seq = new AtomicLong(200L);
    doAnswer(
            invocation -> {
              NewMemberCommand cmd = invocation.getArgument(0);
              cmd.setId(seq.incrementAndGet());
              return 1;
            })
        .when(authMemberMapper)
        .insertMember(any(NewMemberCommand.class));
    when(memberRoleMapper.insertRole(anyLong(), anyString())).thenReturn(1);
    when(sellerProfileMapper.insertSellerProfile(any(NewSellerProfileCommand.class))).thenReturn(1);
  }

  @Test
  void sellerSignupSucceedsEncryptsPiiAndConsumesTicketAtomically() {
    NaverUserProfile profile =
        new NaverUserProfile(
            "naver-seller-1",
            "이예시",
            "seller@example.com",
            "01023456789",
            "https://ssl.pstatic.net/seller.jpg");
    String ticket = ticketStore.issue(AuthFlow.SELLER, "/seller/products", profile).ticket();

    SellerSignupRequest request =
        new SellerSignupRequest(
            new MemberSignupBasicRequest(
                "이예시", "seller@example.com", "010-2345-6789", "https://ssl.pstatic.net/seller.jpg"),
            new SellerSignupProfileRequest(
                "이예시",
                "1990-05-12",
                "꼬물 장난감 상점",
                "https://example.com/store/20",
                "아이의 즐거운 놀이를 위한 장난감 상점입니다.",
                "02-1234-5678",
                "06236",
                "서울특별시 강남구 테헤란로 100",
                "2층",
                "1168010100",
                "DONG"),
            true,
            true);

    SellerSignupService.SellerSignupOutcome outcome = signupService.signupSeller(ticket, request);

    assertThat(outcome.body().member().id()).isEqualTo("201");
    assertThat(outcome.body().member().role()).isEqualTo("SELLER");
    assertThat(outcome.body().member().name()).isEqualTo("이예시");
    assertThat(outcome.body().member().email()).isEqualTo("seller@example.com");
    assertThat(outcome.body().member().phone()).isEqualTo("010-****-6789");
    assertThat(outcome.body().member().nickname()).isEqualTo("꼬물 장난감 상점");
    assertThat(outcome.body().member().region()).isEqualTo("역삼동");

    assertThat(outcome.body().seller().id()).isEqualTo("201");
    assertThat(outcome.body().seller().displayName()).isEqualTo("꼬물 장난감 상점");
    assertThat(outcome.body().seller().introduction()).isEqualTo("아이의 즐거운 놀이를 위한 장난감 상점입니다.");
    assertThat(outcome.body().seller().customerPhone()).isEqualTo("0212345678");
    assertThat(outcome.body().seller().storeUrl()).isEqualTo("https://example.com/store/20");
    assertThat(outcome.body().seller().legalName()).isEqualTo("이예시");
    assertThat(outcome.body().seller().birthDateMasked()).isEqualTo("1990-**-**");
    assertThat(outcome.body().seller().postalCode()).isEqualTo("06236");
    assertThat(outcome.body().seller().roadAddress()).isEqualTo("서울특별시 강남구 테헤란로 100");
    assertThat(outcome.body().seller().detailAddress()).isEqualTo("2층");
    assertThat(outcome.body().seller().createdAt()).isEqualTo("2026-12-22T01:00:00.000000Z");
    assertThat(outcome.body().seller().updatedAt()).isEqualTo("2026-12-22T01:00:00.000000Z");

    assertThat(outcome.body().returnTo()).isEqualTo("/seller/products");
    assertThat(outcome.body().expiresAt()).isEqualTo("2026-12-22T13:00:00.000000Z");
    assertThat(jwtService.verify(outcome.authJwt())).isEqualTo(201L);
    assertThat(csrfService.verify(outcome.authJwt(), outcome.csrfToken(), outcome.csrfToken()))
        .isTrue();

    ArgumentCaptor<NewSellerProfileCommand> sellerCaptor =
        ArgumentCaptor.forClass(NewSellerProfileCommand.class);
    verify(sellerProfileMapper).insertSellerProfile(sellerCaptor.capture());
    NewSellerProfileCommand savedSeller = sellerCaptor.getValue();
    assertThat(savedSeller.getMemberId()).isEqualTo(201L);
    assertThat(savedSeller.getBirthDateEnc()).startsWith("v1:");
    assertThat(piiCipher.decrypt(savedSeller.getBirthDateEnc())).isEqualTo("1990-05-12");
    assertThat(savedSeller.getRoadAddressEnc()).startsWith("v1:");
    assertThat(piiCipher.decrypt(savedSeller.getRoadAddressEnc())).isEqualTo("서울특별시 강남구 테헤란로 100");
    assertThat(savedSeller.getDetailAddressEnc()).startsWith("v1:");
    assertThat(piiCipher.decrypt(savedSeller.getDetailAddressEnc())).isEqualTo("2층");

    verify(memberRoleMapper).insertRole(201L, "SELLER");

    // Reusing consumed ticket fails with 401 SIGNUP_TICKET_EXPIRED
    assertThatThrownBy(() -> signupService.signupSeller(ticket, request))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.SIGNUP_TICKET_EXPIRED);
  }

  @Test
  void optionalFieldsCanBeOmittedOrBlankAndNonSellerReturnToFallsBackToSellerHome() {
    NaverUserProfile sparseProfile = new NaverUserProfile("naver-seller-2", null, null, null, null);
    String ticket = ticketStore.issue(AuthFlow.SELLER, "/me", sparseProfile).ticket();

    SellerSignupRequest request =
        new SellerSignupRequest(
            new MemberSignupBasicRequest("보완대표", "fill@example.com", "010-1111-2222", "   "),
            new SellerSignupProfileRequest(
                "보완대표",
                "   ",
                "꼬물스토어",
                null,
                "안전한 유아용품 전문 스토어",
                "021112222",
                "06236",
                "서울특별시 강남구 테헤란로 100",
                "  ",
                "1168010100",
                "DONG"),
            true,
            true);

    SellerSignupService.SellerSignupOutcome outcome = signupService.signupSeller(ticket, request);

    assertThat(outcome.body().member().profileImageUrl()).isNull();
    assertThat(outcome.body().seller().birthDateMasked()).isNull();
    assertThat(outcome.body().seller().storeUrl()).isNull();
    assertThat(outcome.body().seller().detailAddress()).isNull();
    // Non-/seller return_to falls back to /seller
    assertThat(outcome.body().returnTo()).isEqualTo("/seller");
  }

  @Test
  void generatesUniqueNicknameWhenDisplayNameIsTooLongOrCollides() {
    NaverUserProfile profile =
        new NaverUserProfile("naver-seller-3", "김상점", "shop@example.com", "01033334444", null);
    String ticket = ticketStore.issue(AuthFlow.SELLER, "/seller", profile).ticket();

    String longDisplayName = "매우긴유아용품전문스토어꼬물장난감상점강남직영점";
    String truncatedBase = longDisplayName.substring(0, 20);
    when(authMemberMapper.existsByNickname(truncatedBase)).thenReturn(true);

    // First insert collides concurrently on uq_members_4, second succeeds
    doAnswer(
            invocation -> {
              throw new DuplicateKeyException(
                  "Duplicate entry 'dup' for key 'members.uq_members_4'");
            })
        .doAnswer(invocation -> {
          NewMemberCommand cmd = invocation.getArgument(0);
          cmd.setId(305L);
          return 1;
        })
        .when(authMemberMapper)
        .insertMember(any(NewMemberCommand.class));

    SellerSignupRequest request =
        new SellerSignupRequest(
            new MemberSignupBasicRequest("김상점", "shop@example.com", "01033334444", null),
            new SellerSignupProfileRequest(
                "김상점",
                null,
                longDisplayName,
                null,
                "친환경 유아용품",
                "0212345678",
                "06236",
                "서울특별시 강남구 테헤란로 100",
                null,
                "1168010100",
                "DONG"),
            true,
            true);

    SellerSignupService.SellerSignupOutcome outcome = signupService.signupSeller(ticket, request);

    assertThat(outcome.body().member().id()).isEqualTo("305");
    assertThat(outcome.body().member().nickname()).isNotEqualTo(truncatedBase);
    assertThat(
            outcome
                .body()
                .member()
                .nickname()
                .codePointCount(0, outcome.body().member().nickname().length()))
        .isBetween(2, 20);
    verify(authMemberMapper, times(2)).insertMember(any(NewMemberCommand.class));
  }

  @Test
  void invalidSellerFieldsReturn400AndPreserveTicketForRetry() {
    NaverUserProfile profile =
        new NaverUserProfile("naver-seller-4", "박판매", "park@example.com", "01044445555", null);
    String ticket = ticketStore.issue(AuthFlow.SELLER, "/seller", profile).ticket();

    SellerSignupRequest invalid =
        new SellerSignupRequest(
            new MemberSignupBasicRequest("변조이름", "park@example.com", "01044445555", null),
            new SellerSignupProfileRequest(
                " ",
                "2026-02-30",
                "가",
                "http://insecure.example.com",
                "a".repeat(51),
                "1234",
                "1234",
                "",
                "d".repeat(201),
                "1168010100",
                "DONG"),
            false,
            false);

    assertThatThrownBy(() -> signupService.signupSeller(ticket, invalid))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields())
              .extracting(FieldErrorItem::field)
              .contains(
                  "basic.name",
                  "seller.legal_name",
                  "seller.birth_date",
                  "seller.display_name",
                  "seller.store_url",
                  "seller.introduction",
                  "seller.customer_phone",
                  "seller.postal_code",
                  "seller.road_address",
                  "seller.detail_address",
                  "terms_agreed",
                  "privacy_agreed");
        });

    verify(authMemberMapper, never()).insertMember(any());
    verify(sellerProfileMapper, never()).insertSellerProfile(any());

    // Ticket remains usable after fixing input
    SellerSignupRequest valid = validRequest("박판매", "park@example.com", "01044445555");
    assertThat(signupService.signupSeller(ticket, valid).body().member().role())
        .isEqualTo("SELLER");
  }

  @Test
  void unmappedRegionReturns422RegionMappingFailedAndPreservesTicket() {
    NaverUserProfile profile =
        new NaverUserProfile("naver-seller-5", "최지역", "region@example.com", "01055556666", null);
    String ticket = ticketStore.issue(AuthFlow.SELLER, "/seller", profile).ticket();

    when(regionService.resolveForSellerRegistration("9999999999", "DONG"))
        .thenThrow(
            new ApiException(
                MetaErrorCode.REGION_MAPPING_FAILED,
                MetaErrorCode.REGION_MAPPING_FAILED.defaultMessage(),
                List.of(
                    new FieldErrorItem(
                        "seller.region_code", "REGION_MAPPING_FAILED", "미등록 지역 코드"))));

    SellerSignupRequest badRegion =
        new SellerSignupRequest(
            new MemberSignupBasicRequest("최지역", "region@example.com", "01055556666", null),
            new SellerSignupProfileRequest(
                "최지역",
                null,
                "지역상점",
                null,
                "지역 테스트 상점",
                "0212345678",
                "06236",
                "서울특별시 강남구 테헤란로 100",
                null,
                "9999999999",
                "DONG"),
            true,
            true);

    assertThatThrownBy(() -> signupService.signupSeller(ticket, badRegion))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(MetaErrorCode.REGION_MAPPING_FAILED);
          assertThat(apiEx.fields())
              .extracting(FieldErrorItem::field)
              .containsExactly("seller.region_code");
        });

    verify(authMemberMapper, never()).insertMember(any());
  }

  @Test
  void duplicateEmailOrNaverAccountReturns409AndPreservesTicket() {
    NaverUserProfile profile =
        new NaverUserProfile("naver-seller-6", "정중복", "dup@example.com", "01066667777", null);
    String ticket = ticketStore.issue(AuthFlow.SELLER, "/seller", profile).ticket();

    when(authMemberMapper.existsByEmail("dup@example.com")).thenReturn(true);

    SellerSignupRequest request = validRequest("정중복", "dup@example.com", "01066667777");

    assertThatThrownBy(() -> signupService.signupSeller(ticket, request))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(AuthErrorCode.DUPLICATE_ACCOUNT);
          assertThat(apiEx.fields())
              .extracting(FieldErrorItem::field)
              .containsExactly("basic.email");
        });

    verify(authMemberMapper, never()).insertMember(any());
  }

  @Test
  void memberFlowTicketReturnsForbiddenAndIsPreserved() {
    NaverUserProfile profile =
        new NaverUserProfile("naver-member-1", "일반회원", "member@example.com", "01077778888", null);
    String memberTicket = ticketStore.issue(AuthFlow.MEMBER, "/", profile).ticket();

    SellerSignupRequest request = validRequest("일반회원", "member@example.com", "01077778888");

    assertThatThrownBy(() -> signupService.signupSeller(memberTicket, request))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.FORBIDDEN);

    assertThat(ticketStore.consume(memberTicket, AuthFlow.MEMBER).profile().subject())
        .isEqualTo("naver-member-1");
  }

  @Test
  void expiredTicketFailsWithSignupTicketExpired() {
    NaverUserProfile profile =
        new NaverUserProfile("naver-seller-7", "만료업체", "exp@example.com", "01088889999", null);
    String ticket = ticketStore.issue(AuthFlow.SELLER, "/seller", profile).ticket();
    clock.plus(Duration.ofMinutes(10));

    SellerSignupRequest request = validRequest("만료업체", "exp@example.com", "01088889999");

    assertThatThrownBy(() -> signupService.signupSeller(ticket, request))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.SIGNUP_TICKET_EXPIRED);
  }

  @Test
  void sellerProfileInsertFailureRollsBackTransactionBoundaryAndReleasesTicket()
      throws NoSuchMethodException {
    Method txMethod =
        MemberAccountWriter.class.getMethod(
            "createSellerAccount", NewMemberCommand.class, NewSellerProfileCommand.class);
    assertThat(txMethod.isAnnotationPresent(Transactional.class)).isTrue();

    NaverUserProfile profile =
        new NaverUserProfile("naver-seller-8", "트랜잭션", "tx@example.com", "01099990000", null);
    String ticket = ticketStore.issue(AuthFlow.SELLER, "/seller", profile).ticket();

    when(sellerProfileMapper.insertSellerProfile(any(NewSellerProfileCommand.class)))
        .thenThrow(new DataAccessResourceFailureException("seller profile insert failed"))
        .thenReturn(1);

    SellerSignupRequest request = validRequest("트랜잭션", "tx@example.com", "01099990000");

    assertThatThrownBy(() -> signupService.signupSeller(ticket, request))
        .isInstanceOf(DataAccessResourceFailureException.class);

    // Ticket was released on rollback and succeeds on retry
    SellerSignupService.SellerSignupOutcome retried = signupService.signupSeller(ticket, request);
    assertThat(retried.body().seller().displayName()).isEqualTo("꼬물 상점");
  }

  private SellerSignupRequest validRequest(String name, String email, String phone) {
    return new SellerSignupRequest(
        new MemberSignupBasicRequest(name, email, phone, null),
        new SellerSignupProfileRequest(
            name,
            null,
            "꼬물 상점",
            null,
            "유아용품 전문 스토어",
            "0212345678",
            "06236",
            "서울특별시 강남구 테헤란로 100",
            null,
            "1168010100",
            "DONG"),
        true,
        true);
  }
}
