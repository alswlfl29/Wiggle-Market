package com.ssafy.market.message.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.response.PageResponse;
import com.ssafy.market.message.domain.ConversationRecord;
import com.ssafy.market.message.domain.NewConversation;
import com.ssafy.market.message.domain.TradePostConversationContext;
import com.ssafy.market.message.domain.TradeReservationSnapshot;
import com.ssafy.market.message.dto.response.ConversationDetailResponse;
import com.ssafy.market.message.dto.response.ConversationReservationResponse;
import com.ssafy.market.message.dto.response.ConversationSummaryResponse;
import com.ssafy.market.message.error.MessageErrorCode;
import com.ssafy.market.message.mapper.ConversationMapper;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

class ConversationServiceTest {

  private static final LocalDateTime T1 = LocalDateTime.of(2026, 12, 14, 1, 0, 0);
  private static final LocalDateTime T2 = LocalDateTime.of(2026, 12, 14, 2, 0, 0);

  private ConversationMapper mapper;
  private ConversationService service;

  @BeforeEach
  void setUp() {
    mapper = mock(ConversationMapper.class);
    service = new ConversationService(mapper);
  }

  @Test
  void createOrGetConversationCreatesNewOnAvailablePost() {
    when(mapper.findTradePostContext(101L))
        .thenReturn(Optional.of(new TradePostConversationContext(101L, 7L, "AVAILABLE", null)));
    when(mapper.findConversationIdByPostAndRequester(101L, 8L)).thenReturn(Optional.empty());
    doAnswer(
            inv -> {
              NewConversation nc = inv.getArgument(0);
              nc.setId(401L);
              return 1;
            })
        .when(mapper)
        .insertConversation(any(NewConversation.class));
    when(mapper.findConversationDetail(401L, 8L))
        .thenReturn(Optional.of(emptyRecord(401L, 101L, 7L, 8L, "AVAILABLE", null)));

    ConversationCreateResult result = service.createOrGetConversation(8L, "101");

    assertThat(result.created()).isTrue();
    assertThat(result.detail().id()).isEqualTo("401");
    assertThat(result.detail().otherMember().id()).isEqualTo("7");
    assertThat(result.detail().otherMember().nickname()).isEqualTo("작성자");
    assertThat(result.detail().lastMessage()).isNull();
    assertThat(result.detail().seenSequence()).isEqualTo("0");
    assertThat(result.detail().lastSequence()).isEqualTo("0");
    assertThat(result.detail().canSend()).isTrue();
    assertThat(result.detail().canConfirm()).isFalse();
    assertThat(result.detail().canCancel()).isFalse();
    assertThat(result.detail().canComplete()).isFalse();
    assertThat(result.detail().reservation()).isNull();
  }

  @Test
  void createOrGetConversationAllowsNewOnReservedPostAndMasksOtherPartner() {
    when(mapper.findTradePostContext(101L))
        .thenReturn(Optional.of(new TradePostConversationContext(101L, 7L, "RESERVED", null)));
    when(mapper.findConversationIdByPostAndRequester(101L, 9L)).thenReturn(Optional.empty());
    doAnswer(
            inv -> {
              NewConversation nc = inv.getArgument(0);
              nc.setId(402L);
              return 1;
            })
        .when(mapper)
        .insertConversation(any(NewConversation.class));
    when(mapper.findConversationDetail(402L, 9L))
        .thenReturn(Optional.of(emptyRecord(402L, 101L, 7L, 9L, "RESERVED", null)));
    when(mapper.findCurrentReservationByPostId(101L))
        .thenReturn(
            Optional.of(
                new TradeReservationSnapshot(211L, 101L, 8L, "다른예약자", "RESERVED", T1, null)));

    ConversationCreateResult result = service.createOrGetConversation(9L, "101");

    assertThat(result.created()).isTrue();
    assertThat(result.detail().reservation()).isNotNull();
    assertThat(result.detail().reservation().scope())
        .isEqualTo(ConversationReservationResponse.SCOPE_OTHER);
    assertThat(result.detail().reservation().status()).isEqualTo("RESERVED");
    assertThat(result.detail().reservation().id()).isNull();
    assertThat(result.detail().reservation().reservedMember()).isNull();
    assertThat(result.detail().reservation().createdAt()).isNull();
  }

  @Test
  void createOrGetConversationHandlesConcurrentInsertRaceByReturningExisting() {
    when(mapper.findTradePostContext(101L))
        .thenReturn(Optional.of(new TradePostConversationContext(101L, 7L, "AVAILABLE", null)));
    when(mapper.findConversationIdByPostAndRequester(101L, 8L))
        .thenReturn(Optional.empty())
        .thenReturn(Optional.of(401L));
    doThrow(new DuplicateKeyException("uq_conversations_1"))
        .when(mapper)
        .insertConversation(any(NewConversation.class));
    when(mapper.findConversationDetail(401L, 8L))
        .thenReturn(Optional.of(emptyRecord(401L, 101L, 7L, 8L, "AVAILABLE", null)));

    ConversationCreateResult result = service.createOrGetConversation(8L, "101");

    assertThat(result.created()).isFalse();
    assertThat(result.detail().id()).isEqualTo("401");
  }

  @Test
  void createOrGetConversationReusesExistingEvenWhenPostCompletedOrDeleted() {
    when(mapper.findTradePostContext(101L))
        .thenReturn(Optional.of(new TradePostConversationContext(101L, 7L, "AVAILABLE", T2)));
    when(mapper.findConversationIdByPostAndRequester(101L, 8L)).thenReturn(Optional.of(401L));
    when(mapper.findConversationDetail(401L, 8L))
        .thenReturn(Optional.of(emptyRecord(401L, 101L, 7L, 8L, "AVAILABLE", T2)));

    ConversationCreateResult deletedResult = service.createOrGetConversation(8L, "101");

    assertThat(deletedResult.created()).isFalse();
    assertThat(deletedResult.detail().post().deleted()).isTrue();
    assertThat(deletedResult.detail().canSend()).isTrue();
    verify(mapper, never()).insertConversation(any());

    when(mapper.findTradePostContext(102L))
        .thenReturn(Optional.of(new TradePostConversationContext(102L, 7L, "COMPLETED", null)));
    when(mapper.findConversationIdByPostAndRequester(102L, 8L)).thenReturn(Optional.of(402L));
    when(mapper.findConversationDetail(402L, 8L))
        .thenReturn(Optional.of(emptyRecord(402L, 102L, 7L, 8L, "COMPLETED", null)));
    when(mapper.findCurrentReservationByPostId(102L))
        .thenReturn(
            Optional.of(new TradeReservationSnapshot(212L, 102L, 8L, "문의자", "COMPLETED", T1, T2)));

    ConversationCreateResult completedResult = service.createOrGetConversation(8L, "102");

    assertThat(completedResult.created()).isFalse();
    assertThat(completedResult.detail().canSend()).isTrue();
    assertThat(completedResult.detail().reservation().scope())
        .isEqualTo(ConversationReservationResponse.SCOPE_THIS_CONVERSATION);
  }

  @Test
  void createOrGetConversationRejectsOwnPostMissingPostAndClosedNewConversation() {
    when(mapper.findTradePostContext(101L))
        .thenReturn(Optional.of(new TradePostConversationContext(101L, 7L, "AVAILABLE", null)));
    assertThatThrownBy(() -> service.createOrGetConversation(7L, "101"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.OWN_POST);

    when(mapper.findTradePostContext(999L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.createOrGetConversation(8L, "999"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND);

    when(mapper.findTradePostContext(103L))
        .thenReturn(Optional.of(new TradePostConversationContext(103L, 7L, "COMPLETED", null)));
    when(mapper.findConversationIdByPostAndRequester(103L, 8L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.createOrGetConversation(8L, "103"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(MessageErrorCode.TRADE_CLOSED);

    when(mapper.findTradePostContext(104L))
        .thenReturn(Optional.of(new TradePostConversationContext(104L, 7L, "AVAILABLE", T2)));
    when(mapper.findConversationIdByPostAndRequester(104L, 8L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.createOrGetConversation(8L, "104"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(MessageErrorCode.TRADE_CLOSED);
  }

  @Test
  void getConversationDetailComputesButtonsAndMasksOtherReservationForAuthorAndRequester() {
    // Author on AVAILABLE post -> canConfirm=true
    when(mapper.findConversationDetail(401L, 7L))
        .thenReturn(Optional.of(withMessageRecord(401L, 101L, 7L, 8L, "AVAILABLE", null)));
    ConversationDetailResponse authorAvailable = service.getConversationDetail(7L, "401");
    assertThat(authorAvailable.canConfirm()).isTrue();
    assertThat(authorAvailable.canCancel()).isFalse();
    assertThat(authorAvailable.canComplete()).isFalse();
    assertThat(authorAvailable.canSend()).isTrue();
    assertThat(authorAvailable.seenSequence()).isEqualTo("10");

    // Author on RESERVED post with THIS requester -> canCancel=true, canComplete=true
    when(mapper.findConversationDetail(401L, 7L))
        .thenReturn(Optional.of(withMessageRecord(401L, 101L, 7L, 8L, "RESERVED", null)));
    when(mapper.findCurrentReservationByPostId(101L))
        .thenReturn(
            Optional.of(new TradeReservationSnapshot(211L, 101L, 8L, "문의자", "RESERVED", T1, null)));
    ConversationDetailResponse authorReservedSelf = service.getConversationDetail(7L, "401");
    assertThat(authorReservedSelf.canConfirm()).isFalse();
    assertThat(authorReservedSelf.canCancel()).isTrue();
    assertThat(authorReservedSelf.canComplete()).isTrue();
    assertThat(authorReservedSelf.reservation().scope())
        .isEqualTo(ConversationReservationResponse.SCOPE_THIS_CONVERSATION);
    assertThat(authorReservedSelf.reservation().reservedMember().nickname()).isEqualTo("문의자");

    // Author on RESERVED post with ANOTHER requester -> all buttons false, OTHER masked
    when(mapper.findConversationDetail(402L, 7L))
        .thenReturn(Optional.of(withMessageRecord(402L, 101L, 7L, 9L, "RESERVED", null)));
    ConversationDetailResponse authorReservedOther = service.getConversationDetail(7L, "402");
    assertThat(authorReservedOther.canConfirm()).isFalse();
    assertThat(authorReservedOther.canCancel()).isFalse();
    assertThat(authorReservedOther.canComplete()).isFalse();
    assertThat(authorReservedOther.reservation().scope())
        .isEqualTo(ConversationReservationResponse.SCOPE_OTHER);
    assertThat(authorReservedOther.reservation().reservedMember()).isNull();

    // Requester on RESERVED post with THIS requester -> buttons all false, sees own reservation
    when(mapper.findConversationDetail(401L, 8L))
        .thenReturn(Optional.of(withMessageRecord(401L, 101L, 7L, 8L, "RESERVED", null)));
    ConversationDetailResponse requesterReservedSelf = service.getConversationDetail(8L, "401");
    assertThat(requesterReservedSelf.canConfirm()).isFalse();
    assertThat(requesterReservedSelf.canCancel()).isFalse();
    assertThat(requesterReservedSelf.canComplete()).isFalse();
    assertThat(requesterReservedSelf.seenSequence()).isEqualTo("11");
    assertThat(requesterReservedSelf.reservation().scope())
        .isEqualTo(ConversationReservationResponse.SCOPE_THIS_CONVERSATION);

    // Author on deleted post -> deleted=true, canSend=true, all action buttons false
    when(mapper.findConversationDetail(403L, 7L))
        .thenReturn(Optional.of(withMessageRecord(403L, 105L, 7L, 8L, "AVAILABLE", T2)));
    ConversationDetailResponse authorDeleted = service.getConversationDetail(7L, "403");
    assertThat(authorDeleted.post().deleted()).isTrue();
    assertThat(authorDeleted.canSend()).isTrue();
    assertThat(authorDeleted.canConfirm()).isFalse();

    // Non-participant -> 404 RESOURCE_NOT_FOUND
    when(mapper.findConversationDetail(401L, 99L))
        .thenReturn(Optional.of(withMessageRecord(401L, 101L, 7L, 8L, "AVAILABLE", null)));
    assertThatThrownBy(() -> service.getConversationDetail(99L, "401"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND);
  }

  @Test
  void getMyConversationsEnforcesAuthorOwnershipAndPagination() {
    when(mapper.findTradePostContext(101L))
        .thenReturn(Optional.of(new TradePostConversationContext(101L, 7L, "AVAILABLE", null)));
    when(mapper.findConversationsByAuthor(7L, 101L, "%블록\\%\\_%", 2, 0))
        .thenReturn(
            List.of(
                withMessageRecord(401L, 101L, 7L, 8L, "RESERVED", null),
                withMessageRecord(402L, 101L, 7L, 9L, "RESERVED", null)));

    PageResponse<ConversationSummaryResponse> authorPage =
        service.getMyConversations(7L, "AUTHOR", "101", " 블록%_ ", 1, 1);

    assertThat(authorPage.items()).hasSize(1);
    assertThat(authorPage.items().getFirst().otherMember().id()).isEqualTo("8");
    assertThat(authorPage.page()).isEqualTo(1);
    assertThat(authorPage.size()).isEqualTo(1);
    assertThat(authorPage.hasNext()).isTrue();

    // AUTHOR querying someone else's post_id -> 404 RESOURCE_NOT_FOUND
    assertThatThrownBy(() -> service.getMyConversations(8L, "AUTHOR", "101", null, 1, 20))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND);

    // REQUESTER perspective
    when(mapper.findConversationsByRequester(8L, null, null, 21, 0))
        .thenReturn(List.of(withMessageRecord(401L, 101L, 7L, 8L, "AVAILABLE", null)));
    PageResponse<ConversationSummaryResponse> requesterPage =
        service.getMyConversations(8L, "REQUESTER", null, "   ", null, null);
    assertThat(requesterPage.items()).hasSize(1);
    assertThat(requesterPage.items().getFirst().otherMember().id()).isEqualTo("7");
    assertThat(requesterPage.hasNext()).isFalse();
  }

  @Test
  void getMyConversationsValidatesQueryParameters() {
    assertThatThrownBy(() -> service.getMyConversations(7L, null, null, null, 1, 20))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.INVALID_INPUT);

    assertThatThrownBy(() -> service.getMyConversations(7L, "BOTH", null, null, 1, 20))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.INVALID_INPUT);

    assertThatThrownBy(
            () -> service.getMyConversations(7L, "REQUESTER", null, "a".repeat(101), 1, 20))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.INVALID_INPUT);

    assertThatThrownBy(() -> service.getMyConversations(7L, "REQUESTER", null, null, 0, 20))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.INVALID_INPUT);

    assertThatThrownBy(() -> service.getMyConversations(7L, "REQUESTER", null, null, 1, 101))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.INVALID_INPUT);
  }

  private ConversationRecord emptyRecord(
      long id,
      long postId,
      long authorId,
      long requesterId,
      String status,
      LocalDateTime deletedAt) {
    return new ConversationRecord(
        id,
        postId,
        authorId,
        "작성자",
        requesterId,
        "문의자",
        "유아 원목 블록 판매합니다",
        "USED",
        30000L,
        status,
        deletedAt,
        502L,
        "TRADE_IMAGE",
        "image/jpeg",
        184320L,
        T1,
        0L,
        null,
        0L,
        0L,
        0,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null);
  }

  private ConversationRecord withMessageRecord(
      long id,
      long postId,
      long authorId,
      long requesterId,
      String status,
      LocalDateTime deletedAt) {
    return new ConversationRecord(
        id,
        postId,
        authorId,
        "작성자",
        requesterId,
        "문의자",
        "유아 원목 블록 판매합니다",
        "USED",
        30000L,
        status,
        deletedAt,
        502L,
        "TRADE_IMAGE",
        "image/jpeg",
        184320L,
        T1,
        12L,
        T2,
        10L,
        11L,
        1,
        511L,
        "USER",
        requesterId,
        "문의자",
        12L,
        "오늘 저녁 7시에 거래 가능할까요?",
        null,
        T2);
  }
}
