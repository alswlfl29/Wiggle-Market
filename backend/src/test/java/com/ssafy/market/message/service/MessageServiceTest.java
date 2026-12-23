package com.ssafy.market.message.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.message.domain.MessageConversationState;
import com.ssafy.market.message.domain.MessageRecord;
import com.ssafy.market.message.domain.NewUserMessage;
import com.ssafy.market.message.dto.request.SendMessageRequest;
import com.ssafy.market.message.mapper.MessageMapper;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DuplicateKeyException;
import tools.jackson.databind.node.StringNode;

class MessageServiceTest {
  private static final String UUID = "0a7a2534-b628-47b8-9127-c012e53f20af";
  private static final LocalDateTime TIME = LocalDateTime.of(2026, 12, 14, 1, 0);
  private MessageMapper mapper;
  private ConversationStreamPublisher streamPublisher;
  private MessageService service;

  @BeforeEach
  void setup() {
    mapper = mock(MessageMapper.class);
    streamPublisher = mock(ConversationStreamPublisher.class);
    service = new MessageService(mapper, streamPublisher);
  }

  @Test
  void sendsNormalizedBodyAndAllocatesSequenceOnlyOnce() {
    participant(12, 4);
    when(mapper.findBySenderAndRequest(8, UUID)).thenReturn(Optional.empty());
    when(mapper.insertMessage(any()))
        .thenAnswer(inv -> {
          inv.<NewUserMessage>getArgument(0).setId(511L);
          return 1;
        });
    when(mapper.advanceConversation(eq(401L), eq(13L), any())).thenReturn(1);
    when(mapper.findMessage(511)).thenReturn(Optional.of(message(13, 8L, "hello")));
    var result = service.send(8, "401", request("  hello \n"));
    assertThat(result.created()).isTrue();
    assertThat(result.message().clientRequestId()).isEqualTo(UUID);
    var command = ArgumentCaptor.forClass(NewUserMessage.class);
    var order = inOrder(mapper);
    order.verify(mapper).lockConversation(401);
    order.verify(mapper).insertMessage(command.capture());
    order.verify(mapper).advanceConversation(eq(401L), eq(13L), any());
    assertThat(command.getValue().getBody()).isEqualTo("hello");
    assertThat(command.getValue().getSequenceNo()).isEqualTo(13);
    verify(mapper, never()).saveSeen(anyLong(), anyBoolean(), anyLong());
    var payloadCaptor = ArgumentCaptor.forClass(StreamMessagePayload.class);
    verify(streamPublisher).publishAfterCommit(payloadCaptor.capture());
    assertThat(payloadCaptor.getValue())
        .isEqualTo(
            new StreamMessagePayload(
                513L,
                401L,
                "USER",
                8L,
                "sender",
                13L,
                "hello",
                null,
                "2026-12-14T01:00:00.000000Z",
                UUID));
  }

  @Test
  void identicalUuidAndNormalizedInputReturnsExistingWithoutAllocatingSequence() {
    participant(12, 0);
    when(mapper.findBySenderAndRequest(8, UUID)).thenReturn(Optional.of(message(12, 8L, "hello")));
    var result = service.send(8, "401", request(" hello "));
    assertThat(result.created()).isFalse();
    assertThat(result.message().sequenceNo()).isEqualTo("12");
    verify(mapper, never()).insertMessage(any());
    verify(mapper, never()).advanceConversation(anyLong(), anyLong(), any());
    verifyNoInteractions(streamPublisher);
  }

  @Test
  void senderUuidConflictsAcrossBodiesAndConversations() {
    participant(12, 0);
    when(mapper.findBySenderAndRequest(8, UUID)).thenReturn(Optional.of(message(12, 8L, "hello")));
    assertError(
        () -> service.send(8, "401", request("other")), CommonErrorCode.IDEMPOTENCY_CONFLICT);
    when(mapper.findBySenderAndRequest(8, UUID))
        .thenReturn(
            Optional.of(
                new MessageRecord(511, 402, "USER", 8L, "sender", UUID, 1, "hello", null, TIME)));
    assertError(
        () -> service.send(8, "401", request("hello")), CommonErrorCode.IDEMPOTENCY_CONFLICT);
    verify(mapper, never()).advanceConversation(anyLong(), anyLong(), any());
    verifyNoInteractions(streamPublisher);
  }

  @Test
  void uniqueKeyRaceRereadsCommittedWinnerWithoutConsumingSequence() {
    participant(12, 0);
    when(mapper.findBySenderAndRequest(8, UUID))
        .thenReturn(Optional.empty(), Optional.of(message(12, 8L, "hello")));
    when(mapper.insertMessage(any())).thenThrow(new DuplicateKeyException("synthetic"));
    assertThat(service.send(8, "401", request("hello")).created()).isFalse();
    verify(mapper, never()).advanceConversation(anyLong(), anyLong(), any());
    verifyNoInteractions(streamPublisher);
  }

  @Test
  void crossConversationUniqueRaceReturnsConflict() {
    participant(12, 0);
    when(mapper.findBySenderAndRequest(8, UUID))
        .thenReturn(
            Optional.empty(),
            Optional.of(
                new MessageRecord(511, 402, "USER", 8L, "sender", UUID, 1, "hello", null, TIME)));
    when(mapper.insertMessage(any())).thenThrow(new DuplicateKeyException("synthetic"));
    assertError(
        () -> service.send(8, "401", request("hello")), CommonErrorCode.IDEMPOTENCY_CONFLICT);
    verify(mapper, never()).advanceConversation(anyLong(), anyLong(), any());
    verifyNoInteractions(streamPublisher);
  }

  @Test
  void accepts65536UnicodeCodePointsAndRejects65537() {
    participant(1, 0);
    String body = "😀".repeat(65536);
    when(mapper.findBySenderAndRequest(8, UUID)).thenReturn(Optional.of(message(1, 8L, body)));
    assertThat(service.send(8, "401", request(body)).created()).isFalse();
    assertError(() -> service.send(8, "401", request(body + "x")), CommonErrorCode.INVALID_INPUT);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", "\n\t"})
  void rejectsBlankBody(String body) {
    assertError(() -> service.send(8, "401", request(body)), CommonErrorCode.INVALID_INPUT);
    verifyNoInteractions(mapper);
  }

  @Test
  void validatesUuidAndNormalizesCase() {
    assertError(
        () ->
            service.send(
                8,
                "401",
                new SendMessageRequest(
                    StringNode.valueOf("1-1-1-1-1"), StringNode.valueOf("hello"))),
        CommonErrorCode.INVALID_INPUT);
    participant(1, 0);
    when(mapper.findBySenderAndRequest(8, UUID)).thenReturn(Optional.of(message(1, 8L, "hello")));
    assertThat(
            service
                .send(
                    8,
                    "401",
                    new SendMessageRequest(
                        StringNode.valueOf(UUID.toUpperCase()), StringNode.valueOf("hello")))
                .created())
        .isFalse();
  }

  @Test
  void pagesAfterUsingActualBoundaryAndHidesOtherSendersUuid() {
    participant(20, 0);
    when(mapper.findMessages(401L, 10L, null, 3))
        .thenReturn(
            List.of(
                message(11, 7L, "other"), message(12, 8L, "mine"), message(13, null, "system")));
    var page = service.history(8, "401", "10", null, "2");
    assertThat(page.hasMore()).isTrue();
    assertThat(page.nextAfterSequence()).isEqualTo("12");
    assertThat(page.nextBeforeSequence()).isEqualTo("11");
    assertThat(page.lastSequence()).isEqualTo("20");
    assertThat(page.items().getFirst().clientRequestId()).isNull();
    assertThat(page.items().getLast().clientRequestId()).isEqualTo(UUID);
    when(mapper.findMessages(401L, 12L, null, 3)).thenReturn(List.of(message(13, null, "system")));
    var next = service.history(8, "401", page.nextAfterSequence(), null, "2");
    assertThat(next.hasMore()).isFalse();
    assertThat(next.items().getFirst().sender()).isNull();
    assertThat(next.items().getFirst().systemEvent()).isEqualTo("RESERVED");
    verify(mapper, never()).saveSeen(anyLong(), anyBoolean(), anyLong());
  }

  @Test
  void emptyAfterKeepsInputCursorRatherThanServerMaximum() {
    participant(20, 0);
    when(mapper.findMessages(401L, 12L, null, 51)).thenReturn(List.of());
    var page = service.history(8, "401", "12", null, null);
    assertThat(page.nextAfterSequence()).isEqualTo("12");
    assertThat(page.nextBeforeSequence()).isNull();
    assertThat(page.hasMore()).isFalse();
  }

  @Test
  void beforeAndLatestReturnAscendingRecentWindow() {
    participant(20, 0);
    when(mapper.findMessages(401L, null, 15L, 3))
        .thenReturn(List.of(message(14, 8L, "a"), message(13, 7L, "b"), message(12, 7L, "c")));
    var page = service.history(8, "401", null, "15", "2");
    assertThat(page.items()).extracting(m -> m.sequenceNo()).containsExactly("13", "14");
    assertThat(page.nextBeforeSequence()).isEqualTo("13");
    assertThat(page.hasMore()).isTrue();
    when(mapper.findMessages(401L, null, null, 3))
        .thenReturn(List.of(message(20, 8L, "a"), message(19, 7L, "b")));
    assertThat(service.history(8, "401", null, null, "2").items())
        .extracting(m -> m.sequenceNo())
        .containsExactly("19", "20");
  }

  @Test
  void rejectsSimultaneousCursorsAndInvalidLimits() {
    assertError(() -> service.history(8, "401", "0", "1", null), CommonErrorCode.INVALID_CURSOR);
    for (String limit : List.of("0", "101", "1.5", "-1", "abc", "")) {
      assertError(
          () -> service.history(8, "401", null, null, limit), CommonErrorCode.INVALID_CURSOR);
    }
    assertError(() -> service.history(8, "401", null, "0", null), CommonErrorCode.INVALID_CURSOR);
    verifyNoInteractions(mapper);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"-1", "1.1", "01", "9223372036854775808", " "})
  void rejectsInvalidSeenSequence(String seq) {
    assertError(
        () -> service.saveSeen(8, "401", seq == null ? null : StringNode.valueOf(seq)),
        CommonErrorCode.INVALID_CURSOR);
  }

  @Test
  void seenIsMonotonicAndRejectsSequenceBeyondServerMaximum() {
    participant(20, 12);
    when(mapper.countNewMessages(401, 8, 12)).thenReturn(2L);
    var result = service.saveSeen(8, "401", StringNode.valueOf("5"));
    assertThat(result.seenSequence()).isEqualTo("12");
    assertThat(result.newMessageCount()).isEqualTo(2);
    verify(mapper, never()).saveSeen(anyLong(), anyBoolean(), anyLong());
    assertError(
        () -> service.saveSeen(8, "401", StringNode.valueOf("21")), CommonErrorCode.INVALID_CURSOR);
    when(mapper.saveSeen(401, false, 20)).thenReturn(1);
    assertThat(service.saveSeen(8, "401", StringNode.valueOf("20")).seenSequence()).isEqualTo("20");
    verify(mapper).saveSeen(401, false, 20);
  }

  @Test
  void authorSeenUsesAuthorColumnAndZeroIsAllowed() {
    when(mapper.findParticipantAuthorId(401, 7)).thenReturn(Optional.of(7L));
    when(mapper.lockConversation(401))
        .thenReturn(Optional.of(new MessageConversationState(401, 8, 20, 0, 12, TIME)));
    assertThat(service.saveSeen(7, "401", StringNode.valueOf("0")).seenSequence()).isEqualTo("0");
    when(mapper.saveSeen(401, true, 10)).thenReturn(1);
    assertThat(service.saveSeen(7, "401", StringNode.valueOf("10")).seenSequence()).isEqualTo("10");
    verify(mapper).saveSeen(401, true, 10);
  }

  @Test
  void nonParticipantsCannotReadSendOrSaveSeen() {
    assertError(
        () -> service.history(9, "401", null, null, null), CommonErrorCode.RESOURCE_NOT_FOUND);
    assertError(() -> service.send(9, "401", request("hello")), CommonErrorCode.RESOURCE_NOT_FOUND);
    assertError(
        () -> service.saveSeen(9, "401", StringNode.valueOf("0")),
        CommonErrorCode.RESOURCE_NOT_FOUND);
    verify(mapper, never()).lockConversation(anyLong());
    verify(mapper, never()).findMessages(anyLong(), any(), any(), anyInt());
  }

  @Test
  void databaseFailureIsUnavailableWithoutInternalDetails() {
    when(mapper.findParticipantAuthorId(401, 8))
        .thenThrow(new DataAccessResourceFailureException("synthetic"));
    assertError(
        () -> service.send(8, "401", request("hello")), CommonErrorCode.SERVICE_UNAVAILABLE);
  }

  @Test
  void prepareStreamReturnsTargetForParticipantAndRejectsInvalidOrMissingOrDbError() {
    participant(12, 4);
    assertThat(service.prepareStream(8, "401")).isEqualTo(new ConversationStreamTarget(401, 12));

    assertError(() -> service.prepareStream(9, "401"), CommonErrorCode.RESOURCE_NOT_FOUND);
    when(mapper.findParticipantAuthorId(402, 8)).thenReturn(Optional.of(7L));
    when(mapper.findConversation(402)).thenReturn(Optional.empty());
    assertError(() -> service.prepareStream(8, "402"), CommonErrorCode.RESOURCE_NOT_FOUND);

    assertError(() -> service.prepareStream(8, "0"), CommonErrorCode.INVALID_INPUT);
    assertError(() -> service.prepareStream(8, "abc"), CommonErrorCode.INVALID_INPUT);

    when(mapper.findParticipantAuthorId(401, 8))
        .thenThrow(new DataAccessResourceFailureException("synthetic"));
    assertError(() -> service.prepareStream(8, "401"), CommonErrorCode.SERVICE_UNAVAILABLE);
  }

  private void participant(long last, long seen) {
    when(mapper.findParticipantAuthorId(401, 8)).thenReturn(Optional.of(7L));
    var state = new MessageConversationState(401, 8, last, 0, seen, TIME);
    lenient().when(mapper.lockConversation(401)).thenReturn(Optional.of(state));
    lenient().when(mapper.findConversation(401)).thenReturn(Optional.of(state));
  }

  private MessageRecord message(long seq, Long sender, String body) {
    return new MessageRecord(
        500 + seq,
        401,
        sender == null ? "SYSTEM" : "USER",
        sender,
        sender == null ? null : "sender",
        sender == null ? null : UUID,
        seq,
        body,
        sender == null ? "RESERVED" : null,
        TIME);
  }

  private SendMessageRequest request(String body) {
    return new SendMessageRequest(
        StringNode.valueOf(UUID), body == null ? null : StringNode.valueOf(body));
  }

  private void assertError(Runnable action, CommonErrorCode code) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            ApiException.class, ex -> assertThat(ex.errorCode()).isEqualTo(code));
  }
}
