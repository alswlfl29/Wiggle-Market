package com.ssafy.market.message.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.market.message.dto.response.ConversationMessageResponse;
import com.ssafy.market.message.dto.response.ConversationStreamConnectedEvent;
import com.ssafy.market.message.dto.response.ConversationStreamHeartbeatEvent;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

class ConversationStreamBrokerTest {
  private static final Instant FIXED_INSTANT = Instant.parse("2026-12-22T08:00:00.123456Z");
  private static final String FIXED_TIME = "2026-12-22T08:00:00.123456Z";
  private static final String CLIENT_REQUEST_ID = "0a7a2534-b628-47b8-9127-c012e53f20af";

  private Clock clock;

  @BeforeEach
  void setUp() {
    clock = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);
  }

  @AfterEach
  void tearDown() {
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.clearSynchronization();
    }
  }

  @Test
  void subscribeSendsConnectedEventAndIncrementsSubscriberCount() throws Exception {
    SseEmitter emitter = mock(SseEmitter.class);
    ConversationStreamBroker broker =
        new ConversationStreamBroker(clock, 30_000L, ignored -> emitter);

    SseEmitter returned = broker.subscribe(401L, 8L, 12L);

    assertThat(returned).isSameAs(emitter);
    assertThat(broker.subscriberCount(401L)).isEqualTo(1);

    var captor = ArgumentCaptor.forClass(SseEmitter.SseEventBuilder.class);
    verify(emitter).send(captor.capture());
    Set<ResponseBodyEmitter.DataWithMediaType> parts = captor.getValue().build();
    assertThat(extractEventText(parts)).contains("event:connected\n");
    assertThat(extractData(parts, ConversationStreamConnectedEvent.class))
        .isEqualTo(new ConversationStreamConnectedEvent("401", "12", FIXED_TIME));
  }

  @Test
  void publishAfterCommitPublishesOnlyWhenTransactionCommits() throws Exception {
    SseEmitter emitter = mock(SseEmitter.class);
    ConversationStreamBroker broker =
        new ConversationStreamBroker(clock, 30_000L, ignored -> emitter);
    broker.subscribe(401L, 8L, 12L);

    StreamMessagePayload committedPayload = userPayload(13L, "hello");
    TransactionSynchronizationManager.initSynchronization();
    broker.publishAfterCommit(committedPayload);

    // Before commit: only the initial connected event has been sent.
    verify(emitter, times(1)).send(any(SseEmitter.SseEventBuilder.class));

    for (TransactionSynchronization synchronization :
        TransactionSynchronizationManager.getSynchronizations()) {
      synchronization.afterCommit();
    }
    TransactionSynchronizationManager.clearSynchronization();

    verify(emitter, times(2)).send(any(SseEmitter.SseEventBuilder.class));

    // Rollback (clearSynchronization without afterCommit): must not publish.
    TransactionSynchronizationManager.initSynchronization();
    broker.publishAfterCommit(userPayload(14L, "rolled back"));
    TransactionSynchronizationManager.clearSynchronization();

    verify(emitter, times(2)).send(any(SseEmitter.SseEventBuilder.class));
  }

  @Test
  void publishIncludesClientRequestIdOnlyForSenderAndFormatsSystemMessages() throws Exception {
    SseEmitter senderEmitter = mock(SseEmitter.class);
    SseEmitter otherEmitter = mock(SseEmitter.class);
    List<SseEmitter> emitters = List.of(senderEmitter, otherEmitter);
    int[] index = {0};
    ConversationStreamBroker broker =
        new ConversationStreamBroker(clock, 30_000L, ignored -> emitters.get(index[0]++));

    broker.subscribe(401L, 8L, 12L);
    broker.subscribe(401L, 7L, 12L);

    broker.publish(userPayload(13L, "hello"));

    var senderCaptor = ArgumentCaptor.forClass(SseEmitter.SseEventBuilder.class);
    var otherCaptor = ArgumentCaptor.forClass(SseEmitter.SseEventBuilder.class);
    verify(senderEmitter, times(2)).send(senderCaptor.capture());
    verify(otherEmitter, times(2)).send(otherCaptor.capture());

    Set<ResponseBodyEmitter.DataWithMediaType> senderParts =
        senderCaptor.getAllValues().get(1).build();
    assertThat(extractEventText(senderParts)).contains("id:13\n", "event:message\n");
    ConversationMessageResponse senderPayload =
        extractData(senderParts, ConversationMessageResponse.class);
    assertThat(senderPayload.clientRequestId()).isEqualTo(CLIENT_REQUEST_ID);
    assertThat(senderPayload.sender().id()).isEqualTo("8");

    Set<ResponseBodyEmitter.DataWithMediaType> otherParts =
        otherCaptor.getAllValues().get(1).build();
    assertThat(extractEventText(otherParts)).contains("id:13\n", "event:message\n");
    ConversationMessageResponse otherPayload =
        extractData(otherParts, ConversationMessageResponse.class);
    assertThat(otherPayload.clientRequestId()).isNull();
    assertThat(otherPayload.sender().id()).isEqualTo("8");

    broker.publish(
        StreamMessagePayload.system(512L, 401L, 14L, "거래가 예약되었습니다.", "RESERVED", FIXED_TIME));

    verify(senderEmitter, times(3)).send(senderCaptor.capture());
    Set<ResponseBodyEmitter.DataWithMediaType> systemParts =
        senderCaptor.getAllValues().getLast().build();
    assertThat(extractEventText(systemParts)).contains("id:14\n", "event:message\n");
    ConversationMessageResponse systemPayload =
        extractData(systemParts, ConversationMessageResponse.class);
    assertThat(systemPayload.kind()).isEqualTo("SYSTEM");
    assertThat(systemPayload.sender()).isNull();
    assertThat(systemPayload.systemEvent()).isEqualTo("RESERVED");
    assertThat(systemPayload.clientRequestId()).isNull();
  }

  @Test
  void sendHeartbeatsDeliversHeartbeatEventWithServerTime() throws Exception {
    SseEmitter emitter = mock(SseEmitter.class);
    ConversationStreamBroker broker =
        new ConversationStreamBroker(clock, 30_000L, ignored -> emitter);
    broker.subscribe(401L, 8L, 12L);

    broker.sendHeartbeats();

    var captor = ArgumentCaptor.forClass(SseEmitter.SseEventBuilder.class);
    verify(emitter, times(2)).send(captor.capture());
    Set<ResponseBodyEmitter.DataWithMediaType> parts = captor.getAllValues().get(1).build();
    assertThat(extractEventText(parts)).contains("event:heartbeat\n");
    assertThat(extractData(parts, ConversationStreamHeartbeatEvent.class))
        .isEqualTo(new ConversationStreamHeartbeatEvent(FIXED_TIME));
  }

  @Test
  void removesBrokenSubscriberOnIoExceptionAndCleansAllOnShutdown() throws Exception {
    SseEmitter brokenEmitter = mock(SseEmitter.class);
    SseEmitter healthyEmitter = mock(SseEmitter.class);
    List<SseEmitter> emitters = List.of(brokenEmitter, healthyEmitter);
    int[] index = {0};
    ConversationStreamBroker broker =
        new ConversationStreamBroker(clock, 30_000L, ignored -> emitters.get(index[0]++));

    broker.subscribe(401L, 8L, 12L);
    broker.subscribe(401L, 7L, 12L);
    assertThat(broker.subscriberCount(401L)).isEqualTo(2);

    doThrow(new IOException("broken pipe"))
        .when(brokenEmitter)
        .send(any(SseEmitter.SseEventBuilder.class));

    broker.publish(userPayload(13L, "first"));

    assertThat(broker.subscriberCount(401L)).isEqualTo(1);
    verify(brokenEmitter).complete();
    verify(healthyEmitter, times(2)).send(any(SseEmitter.SseEventBuilder.class));

    broker.publish(userPayload(14L, "second"));
    verify(brokenEmitter, times(2)).send(any(SseEmitter.SseEventBuilder.class));
    verify(healthyEmitter, times(3)).send(any(SseEmitter.SseEventBuilder.class));

    broker.shutdown();
    assertThat(broker.subscriberCount(401L)).isEqualTo(0);
    verify(healthyEmitter).complete();
    verify(brokenEmitter, times(1)).complete();
  }

  @Test
  void publishAfterCommitHandlesNullPayloadGracefully() {
    SseEmitter emitter = mock(SseEmitter.class);
    ConversationStreamBroker broker =
        new ConversationStreamBroker(clock, 30_000L, ignored -> emitter);
    broker.publishAfterCommit(null);
    verify(emitter, never()).complete();
  }

  private StreamMessagePayload userPayload(long sequenceNo, String body) {
    return new StreamMessagePayload(
        500L + sequenceNo,
        401L,
        "USER",
        8L,
        "sender",
        sequenceNo,
        body,
        null,
        FIXED_TIME,
        CLIENT_REQUEST_ID);
  }

  private String extractEventText(Set<ResponseBodyEmitter.DataWithMediaType> parts) {
    StringBuilder sb = new StringBuilder();
    for (ResponseBodyEmitter.DataWithMediaType part : parts) {
      if (part.getData() instanceof String text) {
        sb.append(text);
      }
    }
    return sb.toString();
  }

  private <T> T extractData(Set<ResponseBodyEmitter.DataWithMediaType> parts, Class<T> type) {
    for (ResponseBodyEmitter.DataWithMediaType part : parts) {
      if (type.isInstance(part.getData())) {
        return type.cast(part.getData());
      }
    }
    throw new AssertionError("Expected event data of type " + type.getSimpleName());
  }
}
