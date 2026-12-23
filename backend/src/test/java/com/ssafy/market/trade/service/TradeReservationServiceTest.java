package com.ssafy.market.trade.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.auth.security.MemberRoleMapper;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.message.service.ConversationStreamPublisher;
import com.ssafy.market.message.service.StreamMessagePayload;
import com.ssafy.market.trade.domain.ConversationLockRow;
import com.ssafy.market.trade.domain.NewSystemMessageCommand;
import com.ssafy.market.trade.domain.NewTradeReservationCommand;
import com.ssafy.market.trade.domain.SystemMessageRow;
import com.ssafy.market.trade.domain.TradePostLockRow;
import com.ssafy.market.trade.domain.TradeReservationRow;
import com.ssafy.market.trade.domain.TradeReservationStatus;
import com.ssafy.market.trade.domain.TradeStatus;
import com.ssafy.market.trade.domain.TradeType;
import com.ssafy.market.trade.dto.request.TradeReservationConfirmRequest;
import com.ssafy.market.trade.dto.response.TradeReservationActionResponse;
import com.ssafy.market.trade.error.TradeErrorCode;
import com.ssafy.market.trade.mapper.TradePostMapper;
import com.ssafy.market.trade.mapper.TradeReservationMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.node.IntNode;
import tools.jackson.databind.node.NullNode;
import tools.jackson.databind.node.StringNode;

@ExtendWith(MockitoExtension.class)
class TradeReservationServiceTest {

  private static final Instant FIXED_INSTANT = Instant.parse("2026-12-22T08:00:00.123456Z");
  private static final LocalDateTime FIXED_UTC =
      LocalDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC);
  private static final AuthenticatedMember AUTHOR = new AuthenticatedMember(7L, MemberRole.MEMBER);

  @Mock private TradePostMapper tradePostMapper;
  @Mock private TradeReservationMapper tradeReservationMapper;
  @Mock private MemberRoleMapper memberRoleMapper;
  @Mock private ConversationStreamPublisher streamPublisher;

  private TradeReservationService service;

  @BeforeEach
  void setUp() {
    service =
        new TradeReservationService(
            tradePostMapper,
            tradeReservationMapper,
            memberRoleMapper,
            Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC),
            streamPublisher);
  }

  @Test
  void confirmsNewReservationAtomicallyInPostReservationConversationLockOrder() {
    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(postLock(101L, 7L, TradeStatus.AVAILABLE, null)));
    when(tradeReservationMapper.lockReservationsByPostId(101L)).thenReturn(List.of());
    when(tradeReservationMapper.lockConversationById(401L))
        .thenReturn(
            Optional.of(new ConversationLockRow(401L, 101L, 8L, 12L, FIXED_UTC.minusMinutes(5))));
    when(memberRoleMapper.findCurrentRole(8L)).thenReturn(Optional.of("MEMBER"));
    when(tradeReservationMapper.findMemberNicknameById(8L)).thenReturn(Optional.of("블록사랑"));
    when(tradeReservationMapper.markPostReserved(101L, FIXED_UTC)).thenReturn(1);
    doAnswer(
            inv -> {
              NewTradeReservationCommand cmd = inv.getArgument(0);
              cmd.setId(211L);
              return 1;
            })
        .when(tradeReservationMapper)
        .insertReservation(any(NewTradeReservationCommand.class));
    doAnswer(
            inv -> {
              NewSystemMessageCommand cmd = inv.getArgument(0);
              cmd.setId(512L);
              return 1;
            })
        .when(tradeReservationMapper)
        .insertSystemMessage(any(NewSystemMessageCommand.class));
    when(tradeReservationMapper.advanceConversationLastMessage(401L, 13L, FIXED_UTC)).thenReturn(1);

    TradeReservationConfirmResult result =
        service.confirmReservation(AUTHOR, "101", confirmRequest("401", null));

    assertThat(result.created()).isTrue();
    assertThat(result.response().postStatus()).isEqualTo("RESERVED");
    assertThat(result.response().reservation().id()).isEqualTo("211");
    assertThat(result.response().reservation().postId()).isEqualTo("101");
    assertThat(result.response().reservation().reservedMember().id()).isEqualTo("8");
    assertThat(result.response().reservation().reservedMember().nickname()).isEqualTo("블록사랑");
    assertThat(result.response().reservation().status()).isEqualTo("RESERVED");
    assertThat(result.response().reservation().createdAt())
        .isEqualTo("2026-12-22T08:00:00.123456Z");
    assertThat(result.response().reservation().endedAt()).isNull();
    assertThat(result.response().systemMessage().id()).isEqualTo("512");
    assertThat(result.response().systemMessage().conversationId()).isEqualTo("401");
    assertThat(result.response().systemMessage().kind()).isEqualTo("SYSTEM");
    assertThat(result.response().systemMessage().sender()).isNull();
    assertThat(result.response().systemMessage().sequenceNo()).isEqualTo("13");
    assertThat(result.response().systemMessage().body()).isEqualTo("거래가 예약되었습니다.");
    assertThat(result.response().systemMessage().systemEvent()).isEqualTo("RESERVED");

    InOrder order = inOrder(tradePostMapper, tradeReservationMapper);
    order.verify(tradePostMapper).lockTradePostById(101L);
    order.verify(tradeReservationMapper).lockReservationsByPostId(101L);
    order.verify(tradeReservationMapper).lockConversationById(401L);

    ArgumentCaptor<StreamMessagePayload> payloadCaptor =
        ArgumentCaptor.forClass(StreamMessagePayload.class);
    verify(streamPublisher).publishAfterCommit(payloadCaptor.capture());
    assertThat(payloadCaptor.getValue())
        .isEqualTo(
            StreamMessagePayload.system(
                512L, 401L, 13L, "거래가 예약되었습니다.", "RESERVED", "2026-12-22T08:00:00.123456Z"));
  }

  @Test
  void replaysSameConversationRequestAfterCancelWithoutCreatingNewReservation() {
    LocalDateTime t1 = FIXED_UTC.minusMinutes(10);
    LocalDateTime t2 = FIXED_UTC.minusMinutes(5);
    TradeReservationRow cancelled =
        new TradeReservationRow(211L, 101L, 8L, TradeReservationStatus.CANCELLED, t1, t2);
    SystemMessageRow existingMsg =
        new SystemMessageRow(512L, 401L, "SYSTEM", 13L, "거래가 예약되었습니다.", "RESERVED", t1);

    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(postLock(101L, 7L, TradeStatus.AVAILABLE, null)));
    when(tradeReservationMapper.lockReservationsByPostId(101L)).thenReturn(List.of(cancelled));
    when(tradeReservationMapper.lockConversationById(401L))
        .thenReturn(Optional.of(new ConversationLockRow(401L, 101L, 8L, 14L, t2)));
    when(memberRoleMapper.findCurrentRole(8L)).thenReturn(Optional.of("MEMBER"));
    when(tradeReservationMapper.findSystemMessage(401L, 211L, "RESERVED"))
        .thenReturn(Optional.of(existingMsg));
    when(tradeReservationMapper.findMemberNicknameById(8L)).thenReturn(Optional.of("블록사랑"));

    TradeReservationConfirmResult result =
        service.confirmReservation(AUTHOR, "101", confirmRequest("401", null));

    assertThat(result.created()).isFalse();
    assertThat(result.response().postStatus()).isEqualTo("AVAILABLE");
    assertThat(result.response().reservation().id()).isEqualTo("211");
    assertThat(result.response().reservation().status()).isEqualTo("CANCELLED");
    assertThat(result.response().reservation().endedAt()).isNotNull();
    assertThat(result.response().systemMessage().id()).isEqualTo("512");
    verify(tradeReservationMapper, never()).insertReservation(any());
    verify(tradeReservationMapper, never()).insertSystemMessage(any());
    verify(tradeReservationMapper, never()).markPostReserved(eq(101L), any());
    verifyNoInteractions(streamPublisher);
  }

  @Test
  void rejectsDifferentConversationWhenPostAlreadyReserved() {
    TradeReservationRow active =
        new TradeReservationRow(211L, 101L, 8L, TradeReservationStatus.RESERVED, FIXED_UTC, null);

    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(postLock(101L, 7L, TradeStatus.RESERVED, null)));
    when(tradeReservationMapper.lockReservationsByPostId(101L)).thenReturn(List.of(active));
    when(tradeReservationMapper.lockConversationById(402L))
        .thenReturn(Optional.of(new ConversationLockRow(402L, 101L, 9L, 3L, FIXED_UTC)));
    when(memberRoleMapper.findCurrentRole(9L)).thenReturn(Optional.of("MEMBER"));

    assertThatThrownBy(() -> service.confirmReservation(AUTHOR, "101", confirmRequest("402", null)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(TradeErrorCode.ALREADY_RESERVED);
  }

  @Test
  void rejectsDifferentConversationWithStaleExpectedIdWhenPostReturnedToAvailable() {
    TradeReservationRow cancelled =
        new TradeReservationRow(
            211L,
            101L,
            8L,
            TradeReservationStatus.CANCELLED,
            FIXED_UTC.minusMinutes(10),
            FIXED_UTC);

    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(postLock(101L, 7L, TradeStatus.AVAILABLE, null)));
    when(tradeReservationMapper.lockReservationsByPostId(101L)).thenReturn(List.of(cancelled));
    when(tradeReservationMapper.lockConversationById(402L))
        .thenReturn(Optional.of(new ConversationLockRow(402L, 101L, 9L, 3L, FIXED_UTC)));
    when(memberRoleMapper.findCurrentRole(9L)).thenReturn(Optional.of("MEMBER"));

    assertThatThrownBy(() -> service.confirmReservation(AUTHOR, "101", confirmRequest("402", null)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(TradeErrorCode.RESERVATION_PRECONDITION_FAILED);
  }

  @Test
  void rejectsUnknownExpectedLatestReservationId() {
    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(postLock(101L, 7L, TradeStatus.AVAILABLE, null)));
    when(tradeReservationMapper.lockReservationsByPostId(101L)).thenReturn(List.of());
    when(tradeReservationMapper.lockConversationById(401L))
        .thenReturn(Optional.of(new ConversationLockRow(401L, 101L, 8L, 1L, FIXED_UTC)));
    when(memberRoleMapper.findCurrentRole(8L)).thenReturn(Optional.of("MEMBER"));

    assertThatThrownBy(
            () -> service.confirmReservation(AUTHOR, "101", confirmRequest("401", "999")))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(TradeErrorCode.RESERVATION_PRECONDITION_FAILED);
  }

  @Test
  void rejectsConversationFromAnotherPostWith404() {
    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(postLock(101L, 7L, TradeStatus.AVAILABLE, null)));
    when(tradeReservationMapper.lockReservationsByPostId(101L)).thenReturn(List.of());
    when(tradeReservationMapper.lockConversationById(401L))
        .thenReturn(Optional.of(new ConversationLockRow(401L, 999L, 8L, 1L, FIXED_UTC)));

    assertThatThrownBy(() -> service.confirmReservation(AUTHOR, "101", confirmRequest("401", null)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND);
  }

  @Test
  void rejectsNonAuthorAndDeletedPostWith404() {
    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(postLock(101L, 99L, TradeStatus.AVAILABLE, null)));

    assertThatThrownBy(() -> service.confirmReservation(AUTHOR, "101", confirmRequest("401", null)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND);

    when(tradePostMapper.lockTradePostById(102L))
        .thenReturn(Optional.of(postLock(102L, 7L, TradeStatus.AVAILABLE, FIXED_UTC)));

    assertThatThrownBy(() -> service.confirmReservation(AUTHOR, "102", confirmRequest("401", null)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND);
  }

  @Test
  void rejectsSelfConversationAndNonMemberRequesterWithStateConflict() {
    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(postLock(101L, 7L, TradeStatus.AVAILABLE, null)));
    when(tradeReservationMapper.lockReservationsByPostId(101L)).thenReturn(List.of());
    when(tradeReservationMapper.lockConversationById(401L))
        .thenReturn(Optional.of(new ConversationLockRow(401L, 101L, 7L, 1L, FIXED_UTC)));

    assertThatThrownBy(() -> service.confirmReservation(AUTHOR, "101", confirmRequest("401", null)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.STATE_CONFLICT);

    when(tradeReservationMapper.lockConversationById(402L))
        .thenReturn(Optional.of(new ConversationLockRow(402L, 101L, 15L, 1L, FIXED_UTC)));
    when(memberRoleMapper.findCurrentRole(15L)).thenReturn(Optional.of("SELLER"));

    assertThatThrownBy(() -> service.confirmReservation(AUTHOR, "101", confirmRequest("402", null)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.STATE_CONFLICT);
  }

  @Test
  void rejectsMissingOrMalformedRequestKeysWithInvalidInput() {
    TradeReservationConfirmRequest omittedExpected = new TradeReservationConfirmRequest();
    omittedExpected.setConversationId(StringNode.valueOf("401"));

    assertThatThrownBy(() -> service.confirmReservation(AUTHOR, "101", omittedExpected))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields())
              .extracting(f -> f.field())
              .containsExactly("expected_latest_reservation_id");
        });

    TradeReservationConfirmRequest numericIds = new TradeReservationConfirmRequest();
    numericIds.setConversationId(IntNode.valueOf(401));
    numericIds.setExpectedLatestReservationId(IntNode.valueOf(211));

    assertThatThrownBy(() -> service.confirmReservation(AUTHOR, "101", numericIds))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields())
              .extracting(f -> f.field())
              .containsExactly("conversation_id", "expected_latest_reservation_id");
        });
  }

  @Test
  void cancelsActiveReservationAtomicallyInCanonicalLockOrder() {
    LocalDateTime createdAt = FIXED_UTC.minusMinutes(10);
    TradeReservationRow active =
        new TradeReservationRow(211L, 101L, 8L, TradeReservationStatus.RESERVED, createdAt, null);

    when(tradeReservationMapper.findPostIdByReservationId(211L)).thenReturn(Optional.of(101L));
    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(postLock(101L, 7L, TradeStatus.RESERVED, null)));
    when(tradeReservationMapper.lockReservationsByPostId(101L)).thenReturn(List.of(active));
    when(tradeReservationMapper.lockConversationByPostAndRequester(101L, 8L))
        .thenReturn(Optional.of(new ConversationLockRow(401L, 101L, 8L, 12L, createdAt)));
    when(tradeReservationMapper.findMemberNicknameById(8L)).thenReturn(Optional.of("블록사랑"));
    when(tradeReservationMapper.markReservationCancelled(211L, 7L, FIXED_UTC)).thenReturn(1);
    when(tradeReservationMapper.markPostAvailable(101L, FIXED_UTC)).thenReturn(1);
    doAnswer(
            inv -> {
              NewSystemMessageCommand cmd = inv.getArgument(0);
              cmd.setId(513L);
              return 1;
            })
        .when(tradeReservationMapper)
        .insertSystemMessage(any(NewSystemMessageCommand.class));
    when(tradeReservationMapper.advanceConversationLastMessage(401L, 13L, FIXED_UTC)).thenReturn(1);

    TradeReservationActionResponse response = service.cancelReservation(AUTHOR, "211");

    assertThat(response.postStatus()).isEqualTo("AVAILABLE");
    assertThat(response.reservation().id()).isEqualTo("211");
    assertThat(response.reservation().postId()).isEqualTo("101");
    assertThat(response.reservation().reservedMember().id()).isEqualTo("8");
    assertThat(response.reservation().reservedMember().nickname()).isEqualTo("블록사랑");
    assertThat(response.reservation().status()).isEqualTo("CANCELLED");
    assertThat(response.reservation().createdAt()).isEqualTo("2026-12-22T07:50:00.123456Z");
    assertThat(response.reservation().endedAt()).isEqualTo("2026-12-22T08:00:00.123456Z");
    assertThat(response.systemMessage().id()).isEqualTo("513");
    assertThat(response.systemMessage().conversationId()).isEqualTo("401");
    assertThat(response.systemMessage().kind()).isEqualTo("SYSTEM");
    assertThat(response.systemMessage().sender()).isNull();
    assertThat(response.systemMessage().sequenceNo()).isEqualTo("13");
    assertThat(response.systemMessage().body()).isEqualTo("거래 예약이 취소되었습니다.");
    assertThat(response.systemMessage().systemEvent()).isEqualTo("CANCELLED");

    InOrder order = inOrder(tradePostMapper, tradeReservationMapper);
    order.verify(tradeReservationMapper).findPostIdByReservationId(211L);
    order.verify(tradePostMapper).lockTradePostById(101L);
    order.verify(tradeReservationMapper).lockReservationsByPostId(101L);
    order.verify(tradeReservationMapper).lockConversationByPostAndRequester(101L, 8L);

    ArgumentCaptor<StreamMessagePayload> payloadCaptor =
        ArgumentCaptor.forClass(StreamMessagePayload.class);
    verify(streamPublisher).publishAfterCommit(payloadCaptor.capture());
    assertThat(payloadCaptor.getValue())
        .isEqualTo(
            StreamMessagePayload.system(
                513L, 401L, 13L, "거래 예약이 취소되었습니다.", "CANCELLED", "2026-12-22T08:00:00.123456Z"));
  }

  @Test
  void replaysCancelIdempotentlyAndPreservesSubsequentPostStatus() {
    LocalDateTime t1 = FIXED_UTC.minusMinutes(20);
    LocalDateTime t2 = FIXED_UTC.minusMinutes(10);
    LocalDateTime t3 = FIXED_UTC.minusMinutes(5);
    TradeReservationRow cancelled =
        new TradeReservationRow(211L, 101L, 8L, TradeReservationStatus.CANCELLED, t1, t2);
    TradeReservationRow subsequent =
        new TradeReservationRow(212L, 101L, 9L, TradeReservationStatus.RESERVED, t3, null);
    SystemMessageRow existingCancelMsg =
        new SystemMessageRow(513L, 401L, "SYSTEM", 13L, "거래 예약이 취소되었습니다.", "CANCELLED", t2);

    when(tradeReservationMapper.findPostIdByReservationId(211L)).thenReturn(Optional.of(101L));
    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(postLock(101L, 7L, TradeStatus.RESERVED, null)));
    when(tradeReservationMapper.lockReservationsByPostId(101L))
        .thenReturn(List.of(cancelled, subsequent));
    when(tradeReservationMapper.lockConversationByPostAndRequester(101L, 8L))
        .thenReturn(Optional.of(new ConversationLockRow(401L, 101L, 8L, 13L, t2)));
    when(tradeReservationMapper.findSystemMessage(401L, 211L, "CANCELLED"))
        .thenReturn(Optional.of(existingCancelMsg));
    when(tradeReservationMapper.findMemberNicknameById(8L)).thenReturn(Optional.of("블록사랑"));

    TradeReservationActionResponse response = service.cancelReservation(AUTHOR, "211");

    assertThat(response.postStatus()).isEqualTo("RESERVED");
    assertThat(response.reservation().id()).isEqualTo("211");
    assertThat(response.reservation().status()).isEqualTo("CANCELLED");
    assertThat(response.systemMessage().id()).isEqualTo("513");
    verify(tradeReservationMapper, never()).markReservationCancelled(eq(211L), eq(7L), any());
    verify(tradeReservationMapper, never()).markPostAvailable(eq(101L), any());
    verify(tradeReservationMapper, never()).insertSystemMessage(any());
    verifyNoInteractions(streamPublisher);
  }

  @Test
  void rejectsCancelOnCompletedReservationWithConflict() {
    LocalDateTime t1 = FIXED_UTC.minusMinutes(10);
    TradeReservationRow completed =
        new TradeReservationRow(211L, 101L, 8L, TradeReservationStatus.COMPLETED, t1, FIXED_UTC);

    when(tradeReservationMapper.findPostIdByReservationId(211L)).thenReturn(Optional.of(101L));
    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(postLock(101L, 7L, TradeStatus.COMPLETED, null)));
    when(tradeReservationMapper.lockReservationsByPostId(101L)).thenReturn(List.of(completed));
    when(tradeReservationMapper.lockConversationByPostAndRequester(101L, 8L))
        .thenReturn(Optional.of(new ConversationLockRow(401L, 101L, 8L, 13L, FIXED_UTC)));

    assertThatThrownBy(() -> service.cancelReservation(AUTHOR, "211"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(TradeErrorCode.RESERVATION_ALREADY_COMPLETED);
  }

  @Test
  void completesActiveReservationAtomicallyInCanonicalLockOrder() {
    LocalDateTime createdAt = FIXED_UTC.minusMinutes(10);
    TradeReservationRow active =
        new TradeReservationRow(211L, 101L, 8L, TradeReservationStatus.RESERVED, createdAt, null);

    when(tradeReservationMapper.findPostIdByReservationId(211L)).thenReturn(Optional.of(101L));
    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(postLock(101L, 7L, TradeStatus.RESERVED, null)));
    when(tradeReservationMapper.lockReservationsByPostId(101L)).thenReturn(List.of(active));
    when(tradeReservationMapper.lockConversationByPostAndRequester(101L, 8L))
        .thenReturn(Optional.of(new ConversationLockRow(401L, 101L, 8L, 12L, createdAt)));
    when(tradeReservationMapper.findMemberNicknameById(8L)).thenReturn(Optional.of("블록사랑"));
    when(tradeReservationMapper.markReservationCompleted(211L, FIXED_UTC)).thenReturn(1);
    when(tradeReservationMapper.markPostCompleted(101L, FIXED_UTC)).thenReturn(1);
    doAnswer(
            inv -> {
              NewSystemMessageCommand cmd = inv.getArgument(0);
              cmd.setId(514L);
              return 1;
            })
        .when(tradeReservationMapper)
        .insertSystemMessage(any(NewSystemMessageCommand.class));
    when(tradeReservationMapper.advanceConversationLastMessage(401L, 13L, FIXED_UTC)).thenReturn(1);

    TradeReservationActionResponse response = service.completeReservation(AUTHOR, "211");

    assertThat(response.postStatus()).isEqualTo("COMPLETED");
    assertThat(response.reservation().id()).isEqualTo("211");
    assertThat(response.reservation().status()).isEqualTo("COMPLETED");
    assertThat(response.reservation().endedAt()).isEqualTo("2026-12-22T08:00:00.123456Z");
    assertThat(response.systemMessage().id()).isEqualTo("514");
    assertThat(response.systemMessage().sequenceNo()).isEqualTo("13");
    assertThat(response.systemMessage().body()).isEqualTo("거래가 완료되었습니다.");
    assertThat(response.systemMessage().systemEvent()).isEqualTo("COMPLETED");

    InOrder order = inOrder(tradePostMapper, tradeReservationMapper);
    order.verify(tradeReservationMapper).findPostIdByReservationId(211L);
    order.verify(tradePostMapper).lockTradePostById(101L);
    order.verify(tradeReservationMapper).lockReservationsByPostId(101L);
    order.verify(tradeReservationMapper).lockConversationByPostAndRequester(101L, 8L);

    ArgumentCaptor<StreamMessagePayload> payloadCaptor =
        ArgumentCaptor.forClass(StreamMessagePayload.class);
    verify(streamPublisher).publishAfterCommit(payloadCaptor.capture());
    assertThat(payloadCaptor.getValue())
        .isEqualTo(
            StreamMessagePayload.system(
                514L, 401L, 13L, "거래가 완료되었습니다.", "COMPLETED", "2026-12-22T08:00:00.123456Z"));
  }

  @Test
  void replaysCompleteIdempotentlyWithoutDuplicateMessage() {
    LocalDateTime t1 = FIXED_UTC.minusMinutes(10);
    LocalDateTime t2 = FIXED_UTC.minusMinutes(2);
    TradeReservationRow completed =
        new TradeReservationRow(211L, 101L, 8L, TradeReservationStatus.COMPLETED, t1, t2);
    SystemMessageRow existingCompleteMsg =
        new SystemMessageRow(514L, 401L, "SYSTEM", 13L, "거래가 완료되었습니다.", "COMPLETED", t2);

    when(tradeReservationMapper.findPostIdByReservationId(211L)).thenReturn(Optional.of(101L));
    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(postLock(101L, 7L, TradeStatus.COMPLETED, null)));
    when(tradeReservationMapper.lockReservationsByPostId(101L)).thenReturn(List.of(completed));
    when(tradeReservationMapper.lockConversationByPostAndRequester(101L, 8L))
        .thenReturn(Optional.of(new ConversationLockRow(401L, 101L, 8L, 13L, t2)));
    when(tradeReservationMapper.findSystemMessage(401L, 211L, "COMPLETED"))
        .thenReturn(Optional.of(existingCompleteMsg));
    when(tradeReservationMapper.findMemberNicknameById(8L)).thenReturn(Optional.of("블록사랑"));

    TradeReservationActionResponse response = service.completeReservation(AUTHOR, "211");

    assertThat(response.postStatus()).isEqualTo("COMPLETED");
    assertThat(response.reservation().id()).isEqualTo("211");
    assertThat(response.reservation().status()).isEqualTo("COMPLETED");
    assertThat(response.systemMessage().id()).isEqualTo("514");
    verify(tradeReservationMapper, never()).markReservationCompleted(eq(211L), any());
    verify(tradeReservationMapper, never()).markPostCompleted(eq(101L), any());
    verify(tradeReservationMapper, never()).insertSystemMessage(any());
    verifyNoInteractions(streamPublisher);
  }

  @Test
  void rejectsCompleteOnCancelledReservationWithConflict() {
    LocalDateTime t1 = FIXED_UTC.minusMinutes(10);
    TradeReservationRow cancelled =
        new TradeReservationRow(211L, 101L, 8L, TradeReservationStatus.CANCELLED, t1, FIXED_UTC);

    when(tradeReservationMapper.findPostIdByReservationId(211L)).thenReturn(Optional.of(101L));
    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(postLock(101L, 7L, TradeStatus.AVAILABLE, null)));
    when(tradeReservationMapper.lockReservationsByPostId(101L)).thenReturn(List.of(cancelled));
    when(tradeReservationMapper.lockConversationByPostAndRequester(101L, 8L))
        .thenReturn(Optional.of(new ConversationLockRow(401L, 101L, 8L, 13L, FIXED_UTC)));

    assertThatThrownBy(() -> service.completeReservation(AUTHOR, "211"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(TradeErrorCode.RESERVATION_CANCELLED);
  }

  @Test
  void rejectsBuyerOtherMemberDeletedPostAndMalformedReservationIdOnCancelAndComplete() {
    AuthenticatedMember buyer = new AuthenticatedMember(8L, MemberRole.MEMBER);
    AuthenticatedMember stranger = new AuthenticatedMember(99L, MemberRole.MEMBER);

    when(tradeReservationMapper.findPostIdByReservationId(211L)).thenReturn(Optional.of(101L));
    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(postLock(101L, 7L, TradeStatus.RESERVED, null)));

    assertThatThrownBy(() -> service.cancelReservation(buyer, "211"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND);
    assertThatThrownBy(() -> service.completeReservation(stranger, "211"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND);

    when(tradeReservationMapper.findPostIdByReservationId(212L)).thenReturn(Optional.of(102L));
    when(tradePostMapper.lockTradePostById(102L))
        .thenReturn(Optional.of(postLock(102L, 7L, TradeStatus.AVAILABLE, FIXED_UTC)));

    assertThatThrownBy(() -> service.cancelReservation(AUTHOR, "212"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND);

    assertThatThrownBy(() -> service.cancelReservation(AUTHOR, "0"))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields()).extracting(f -> f.field()).containsExactly("reservation_id");
        });
    assertThatThrownBy(() -> service.completeReservation(AUTHOR, "abc"))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields()).extracting(f -> f.field()).containsExactly("reservation_id");
        });
  }

  private TradeReservationConfirmRequest confirmRequest(
      String conversationId, String expectedLatestReservationId) {
    TradeReservationConfirmRequest req = new TradeReservationConfirmRequest();
    req.setConversationId(StringNode.valueOf(conversationId));
    req.setExpectedLatestReservationId(
        expectedLatestReservationId == null
            ? NullNode.getInstance()
            : StringNode.valueOf(expectedLatestReservationId));
    return req;
  }

  private TradePostLockRow postLock(
      long postId, long authorId, TradeStatus status, LocalDateTime deletedAt) {
    return new TradePostLockRow(
        postId,
        authorId,
        11L,
        1101L,
        TradeType.USED,
        "원목 블록",
        "상태 좋아요",
        10000L,
        "강남역",
        status,
        deletedAt);
  }
}
