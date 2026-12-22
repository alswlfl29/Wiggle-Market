package com.ssafy.market.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.market.auth.domain.AuthFlow;
import com.ssafy.market.auth.domain.NaverUserProfile;
import com.ssafy.market.auth.domain.NewMemberCommand;
import com.ssafy.market.auth.dto.request.MemberSignupBasicRequest;
import com.ssafy.market.auth.dto.request.MemberSignupRequest;
import com.ssafy.market.auth.error.AuthErrorCode;
import com.ssafy.market.auth.mapper.AuthMemberMapper;
import com.ssafy.market.auth.mapper.SellerProfileMapper;
import com.ssafy.market.auth.security.MemberJwtService;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.auth.security.MemberRoleMapper;
import com.ssafy.market.auth.security.SignedCsrfService;
import com.ssafy.market.common.crypto.PiiCipher;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.common.masking.PiiViewMapper;
import com.ssafy.market.meta.domain.ResolvedMemberRegion;
import com.ssafy.market.meta.service.RegionService;
import java.lang.reflect.Method;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.annotation.Transactional;

class MemberSignupServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-22T01:00:00Z");
  private static final String SIGNING_KEY =
      Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());

  private AuthTokenStoresTest.StepClock clock;
  private SignupTicketStore ticketStore;
  private AuthMemberMapper authMemberMapper;
  private MemberRoleMapper memberRoleMapper;
  private RegionService regionService;
  private MemberJwtService jwtService;
  private SignedCsrfService csrfService;
  private MemberAccountWriter accountWriter;
  private MemberSignupService signupService;

  @BeforeEach
  void setUp() {
    clock = new AuthTokenStoresTest.StepClock(NOW);
    ticketStore = new SignupTicketStore(clock);
    authMemberMapper = mock(AuthMemberMapper.class);
    memberRoleMapper = mock(MemberRoleMapper.class);
    regionService = mock(RegionService.class);
    jwtService = new MemberJwtService(SIGNING_KEY, clock);
    csrfService = new SignedCsrfService(jwtService);
    accountWriter =
        new MemberAccountWriter(
            authMemberMapper, memberRoleMapper, mock(SellerProfileMapper.class));
    PiiViewMapper piiViewMapper = new PiiViewMapper(mock(PiiCipher.class));

    signupService =
        new MemberSignupService(
            ticketStore,
            regionService,
            accountWriter,
            new AuthReturnToValidator(),
            piiViewMapper,
            jwtService,
            csrfService,
            clock);

    when(regionService.resolveForMemberRegistration("1168010100", "DONG"))
        .thenReturn(new ResolvedMemberRegion(11L, "역삼동"));
    AtomicLong seq = new AtomicLong(100L);
    doAnswer(
            invocation -> {
              NewMemberCommand cmd = invocation.getArgument(0);
              cmd.setId(seq.incrementAndGet());
              return 1;
            })
        .when(authMemberMapper)
        .insertMember(any(NewMemberCommand.class));
    when(memberRoleMapper.insertRole(anyLong(), anyString())).thenReturn(1);
  }

  @Test
  void signupSucceedsAndConsumesTicketAtomically() {
    NaverUserProfile profile =
        new NaverUserProfile(
            "naver-sub-1",
            "김꼬물",
            "member@example.com",
            "01012345678",
            "https://ssl.pstatic.net/profile.jpg");
    String ticket = ticketStore.issue(AuthFlow.MEMBER, "/me", profile).ticket();

    MemberSignupRequest request =
        new MemberSignupRequest(
            new MemberSignupBasicRequest(
                "김꼬물",
                "member@example.com",
                "010-1234-5678",
                "https://ssl.pstatic.net/profile.jpg"),
            "육아친구",
            "1168010100",
            "DONG",
            true,
            true);

    MemberSignupService.MemberSignupOutcome outcome = signupService.signupMember(ticket, request);

    assertThat(outcome.body().member().id()).isEqualTo("101");
    assertThat(outcome.body().member().role()).isEqualTo("MEMBER");
    assertThat(outcome.body().member().name()).isEqualTo("김꼬물");
    assertThat(outcome.body().member().email()).isEqualTo("member@example.com");
    assertThat(outcome.body().member().phone()).isEqualTo("010-****-5678");
    assertThat(outcome.body().member().nickname()).isEqualTo("육아친구");
    assertThat(outcome.body().member().region()).isEqualTo("역삼동");
    assertThat(outcome.body().returnTo()).isEqualTo("/me");
    assertThat(outcome.body().expiresAt()).isEqualTo("2026-12-22T13:00:00.000000Z");
    assertThat(jwtService.verify(outcome.authJwt())).isEqualTo(101L);
    assertThat(csrfService.verify(outcome.authJwt(), outcome.csrfToken(), outcome.csrfToken()))
        .isTrue();

    verify(memberRoleMapper).insertRole(101L, "MEMBER");

    // Reusing consumed ticket fails with 401 SIGNUP_TICKET_EXPIRED
    assertThatThrownBy(() -> signupService.signupMember(ticket, request))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.SIGNUP_TICKET_EXPIRED);
  }

  @Test
  void missingNaverBasicFieldsCanBeSupplemented() {
    NaverUserProfile sparseProfile = new NaverUserProfile("naver-sub-2", null, null, null, null);
    String ticket = ticketStore.issue(AuthFlow.MEMBER, "/seller/orders", sparseProfile).ticket();

    MemberSignupRequest request =
        new MemberSignupRequest(
            new MemberSignupBasicRequest("보완이름", "filled@example.com", "010-9999-8888", null),
            "보완닉네임",
            "1168010100",
            "DONG",
            true,
            true);

    MemberSignupService.MemberSignupOutcome outcome = signupService.signupMember(ticket, request);

    assertThat(outcome.body().member().name()).isEqualTo("보완이름");
    assertThat(outcome.body().member().email()).isEqualTo("filled@example.com");
    assertThat(outcome.body().member().phone()).isEqualTo("010-****-8888");
    // MEMBER cannot return to /seller/*
    assertThat(outcome.body().returnTo()).isEqualTo("/");
  }

  @Test
  void mismatchedNaverBasicInfoOrMissingConsentPreservesTicketForRetry() {
    NaverUserProfile profile =
        new NaverUserProfile("naver-sub-3", "원본이름", "orig@example.com", "01011112222", null);
    String ticket = ticketStore.issue(AuthFlow.MEMBER, "/", profile).ticket();

    MemberSignupRequest invalid =
        new MemberSignupRequest(
            new MemberSignupBasicRequest("변조이름", "orig@example.com", "01011112222", null),
            "닉네임",
            "1168010100",
            "DONG",
            false,
            true);

    assertThatThrownBy(() -> signupService.signupMember(ticket, invalid))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields())
              .extracting(FieldErrorItem::field)
              .contains("basic.name", "terms_agreed");
        });

    verify(authMemberMapper, never()).insertMember(any());

    // Ticket is still usable within TTL after fixing input
    MemberSignupRequest corrected =
        new MemberSignupRequest(
            new MemberSignupBasicRequest("원본이름", "orig@example.com", "01011112222", null),
            "닉네임",
            "1168010100",
            "DONG",
            true,
            true);
    MemberSignupService.MemberSignupOutcome outcome = signupService.signupMember(ticket, corrected);
    assertThat(outcome.body().member().nickname()).isEqualTo("닉네임");
  }

  @Test
  void invalidRegionPreservesTicketForRetry() {
    NaverUserProfile profile =
        new NaverUserProfile("naver-sub-4", "홍길동", "hong@example.com", "01022223333", null);
    String ticket = ticketStore.issue(AuthFlow.MEMBER, "/", profile).ticket();

    when(regionService.resolveForMemberRegistration("9999999999", "DONG"))
        .thenThrow(
            new ApiException(
                CommonErrorCode.INVALID_INPUT,
                "선택한 지역을 확인할 수 없습니다.",
                List.of(new FieldErrorItem("region_code", "REGION_MAPPING_FAILED", "잘못된 지역"))));

    MemberSignupRequest badRegion =
        new MemberSignupRequest(
            new MemberSignupBasicRequest("홍길동", "hong@example.com", "01022223333", null),
            "길동이",
            "9999999999",
            "DONG",
            true,
            true);

    assertThatThrownBy(() -> signupService.signupMember(ticket, badRegion))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields()).extracting(FieldErrorItem::field).contains("region_code");
        });

    verify(authMemberMapper, never()).insertMember(any());

    MemberSignupRequest goodRegion =
        new MemberSignupRequest(
            new MemberSignupBasicRequest("홍길동", "hong@example.com", "01022223333", null),
            "길동이",
            "1168010100",
            "DONG",
            true,
            true);
    assertThat(signupService.signupMember(ticket, goodRegion).body().member().region())
        .isEqualTo("역삼동");
  }

  @Test
  void duplicateNicknameAndConcurrentUniqueKeyFailurePreserveTicketForRetry() {
    NaverUserProfile profile =
        new NaverUserProfile("naver-sub-5", "이영희", "lee@example.com", "01033334444", null);
    String ticket = ticketStore.issue(AuthFlow.MEMBER, "/", profile).ticket();

    when(authMemberMapper.existsByNickname("중복닉")).thenReturn(true);

    MemberSignupRequest duplicateRequest =
        new MemberSignupRequest(
            new MemberSignupBasicRequest("이영희", "lee@example.com", "01033334444", null),
            "중복닉",
            "1168010100",
            "DONG",
            true,
            true);

    assertThatThrownBy(() -> signupService.signupMember(ticket, duplicateRequest))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(AuthErrorCode.DUPLICATE_ACCOUNT);
          assertThat(apiEx.fields()).extracting(FieldErrorItem::field).containsExactly("nickname");
        });

    // Simulate concurrent insert duplicate key on uq_members_4
    when(authMemberMapper.existsByNickname("동시닉")).thenReturn(false);
    when(authMemberMapper.insertMember(any(NewMemberCommand.class)))
        .thenThrow(
            new DuplicateKeyException("Duplicate entry '동시닉' for key 'members.uq_members_4'"));

    MemberSignupRequest concurrentRequest =
        new MemberSignupRequest(
            new MemberSignupBasicRequest("이영희", "lee@example.com", "01033334444", null),
            "동시닉",
            "1168010100",
            "DONG",
            true,
            true);

    assertThatThrownBy(() -> signupService.signupMember(ticket, concurrentRequest))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(AuthErrorCode.DUPLICATE_ACCOUNT);
          assertThat(apiEx.fields()).extracting(FieldErrorItem::field).containsExactly("nickname");
        });

    // Restore mapper and retry with a fresh nickname using the same ticket
    doAnswer(
            invocation -> {
              NewMemberCommand cmd = invocation.getArgument(0);
              cmd.setId(555L);
              return 1;
            })
        .when(authMemberMapper)
        .insertMember(any(NewMemberCommand.class));

    MemberSignupRequest freshRequest =
        new MemberSignupRequest(
            new MemberSignupBasicRequest("이영희", "lee@example.com", "01033334444", null),
            "새닉네임",
            "1168010100",
            "DONG",
            true,
            true);
    assertThat(signupService.signupMember(ticket, freshRequest).body().member().id())
        .isEqualTo("555");
  }

  @Test
  void wrongFlowReturnsForbiddenAndPreservesSellerTicket() {
    NaverUserProfile profile =
        new NaverUserProfile("naver-sub-6", "판매자", "seller@example.com", "01044445555", null);
    String sellerTicket = ticketStore.issue(AuthFlow.SELLER, "/seller", profile).ticket();

    MemberSignupRequest request =
        new MemberSignupRequest(
            new MemberSignupBasicRequest("판매자", "seller@example.com", "01044445555", null),
            "판매자닉",
            "1168010100",
            "DONG",
            true,
            true);

    assertThatThrownBy(() -> signupService.signupMember(sellerTicket, request))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.FORBIDDEN);

    // Seller ticket was not consumed by failed MEMBER attempt
    assertThat(ticketStore.consume(sellerTicket, AuthFlow.SELLER).profile().subject())
        .isEqualTo("naver-sub-6");
  }

  @Test
  void expiredTicketFailsWithSignupTicketExpired() {
    NaverUserProfile profile =
        new NaverUserProfile("naver-sub-7", "만료", "exp@example.com", "01055556666", null);
    String ticket = ticketStore.issue(AuthFlow.MEMBER, "/", profile).ticket();
    clock.plus(Duration.ofMinutes(10));

    MemberSignupRequest request =
        new MemberSignupRequest(
            new MemberSignupBasicRequest("만료", "exp@example.com", "01055556666", null),
            "만료닉",
            "1168010100",
            "DONG",
            true,
            true);

    assertThatThrownBy(() -> signupService.signupMember(ticket, request))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.SIGNUP_TICKET_EXPIRED);
  }

  @Test
  void roleInsertFailureRollsBackTransactionBoundaryAndReleasesTicketForRetry()
      throws NoSuchMethodException {
    Method txMethod =
        MemberAccountWriter.class.getMethod(
            "createMemberWithRole", NewMemberCommand.class, MemberRole.class);
    assertThat(txMethod.isAnnotationPresent(Transactional.class)).isTrue();

    NaverUserProfile profile =
        new NaverUserProfile("naver-sub-8", "트랜잭션", "tx@example.com", "01066667777", null);
    String ticket = ticketStore.issue(AuthFlow.MEMBER, "/", profile).ticket();

    when(memberRoleMapper.insertRole(anyLong(), anyString()))
        .thenThrow(new DataAccessResourceFailureException("role insert failed"))
        .thenReturn(1);

    MemberSignupRequest request =
        new MemberSignupRequest(
            new MemberSignupBasicRequest("트랜잭션", "tx@example.com", "01066667777", null),
            "트랜잭션닉",
            "1168010100",
            "DONG",
            true,
            true);

    assertThatThrownBy(() -> signupService.signupMember(ticket, request))
        .isInstanceOf(DataAccessResourceFailureException.class);

    // Ticket was released on rollback and succeeds on retry
    MemberSignupService.MemberSignupOutcome retried = signupService.signupMember(ticket, request);
    assertThat(retried.body().member().nickname()).isEqualTo("트랜잭션닉");
  }
}
