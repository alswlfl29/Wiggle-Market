package com.ssafy.market.message.service;

import com.ssafy.market.common.web.ServerTime;
import com.ssafy.market.message.dto.response.ConversationStreamConnectedEvent;
import com.ssafy.market.message.dto.response.ConversationStreamHeartbeatEvent;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongFunction;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Component
@Profile("!bootstrap")
public class ConversationStreamBroker implements ConversationStreamPublisher {
  static final long DEFAULT_TIMEOUT_MS = 1_800_000L;

  private final Clock clock;
  private final long timeoutMs;
  private final LongFunction<SseEmitter> emitterFactory;
  private final ConcurrentHashMap<Long, Set<Subscriber>> subscribersByConversation =
      new ConcurrentHashMap<>();

  @Autowired
  public ConversationStreamBroker(
      Clock clock,
      @Value("${app.message.stream.timeout-ms:" + DEFAULT_TIMEOUT_MS + "}") long timeoutMs) {
    this(clock, timeoutMs, SseEmitter::new);
  }

  ConversationStreamBroker(Clock clock, long timeoutMs, LongFunction<SseEmitter> emitterFactory) {
    this.clock = clock;
    this.timeoutMs = timeoutMs > 0 ? timeoutMs : DEFAULT_TIMEOUT_MS;
    this.emitterFactory = emitterFactory;
  }

  public SseEmitter subscribe(long conversationId, long memberId, long lastSequence) {
    SseEmitter emitter = emitterFactory.apply(timeoutMs);
    Subscriber subscriber = new Subscriber(conversationId, memberId, emitter);
    subscribersByConversation
        .computeIfAbsent(conversationId, ignored -> ConcurrentHashMap.newKeySet())
        .add(subscriber);
    emitter.onCompletion(() -> unregister(subscriber));
    emitter.onTimeout(() -> {
      unregister(subscriber);
      subscriber.completeQuietly();
    });
    emitter.onError(ignored -> unregister(subscriber));

    ConversationStreamConnectedEvent connectedEvent =
        new ConversationStreamConnectedEvent(
            Long.toString(conversationId), Long.toString(lastSequence), ServerTime.now(clock));
    boolean delivered =
        subscriber.send(
            SseEmitter.event().name("connected").data(connectedEvent, MediaType.APPLICATION_JSON));
    if (!delivered) {
      unregister(subscriber);
      subscriber.completeQuietly();
    }
    return emitter;
  }

  @Override
  public void publishAfterCommit(StreamMessagePayload payload) {
    if (payload == null) {
      return;
    }
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCommit() {
              publish(payload);
            }
          });
      return;
    }
    publish(payload);
  }

  public void publish(StreamMessagePayload payload) {
    if (payload == null) {
      return;
    }
    Set<Subscriber> subscribers = subscribersByConversation.get(payload.conversationId());
    if (subscribers == null || subscribers.isEmpty()) {
      return;
    }
    String eventId = Long.toString(payload.sequenceNo());
    for (Subscriber subscriber : List.copyOf(subscribers)) {
      SseEmitter.SseEventBuilder event =
          SseEmitter.event()
              .id(eventId)
              .name("message")
              .data(payload.toResponseForViewer(subscriber.memberId()), MediaType.APPLICATION_JSON);
      if (!subscriber.send(event)) {
        unregister(subscriber);
        subscriber.completeQuietly();
      }
    }
  }

  public void sendHeartbeats() {
    if (subscribersByConversation.isEmpty()) {
      return;
    }
    ConversationStreamHeartbeatEvent heartbeat =
        new ConversationStreamHeartbeatEvent(ServerTime.now(clock));
    for (Set<Subscriber> subscribers : subscribersByConversation.values()) {
      for (Subscriber subscriber : List.copyOf(subscribers)) {
        SseEmitter.SseEventBuilder event =
            SseEmitter.event().name("heartbeat").data(heartbeat, MediaType.APPLICATION_JSON);
        if (!subscriber.send(event)) {
          unregister(subscriber);
          subscriber.completeQuietly();
        }
      }
    }
  }

  public int subscriberCount(long conversationId) {
    Set<Subscriber> subscribers = subscribersByConversation.get(conversationId);
    return subscribers == null ? 0 : subscribers.size();
  }

  @PreDestroy
  public void shutdown() {
    for (Set<Subscriber> subscribers : subscribersByConversation.values()) {
      for (Subscriber subscriber : List.copyOf(subscribers)) {
        unregister(subscriber);
        subscriber.completeQuietly();
      }
    }
    subscribersByConversation.clear();
  }

  private void unregister(Subscriber subscriber) {
    subscribersByConversation.computeIfPresent(
        subscriber.conversationId(),
        (ignored, subscribers) -> {
          subscribers.remove(subscriber);
          return subscribers.isEmpty() ? null : subscribers;
        });
  }

  private static final class Subscriber {
    private final long conversationId;
    private final long memberId;
    private final SseEmitter emitter;
    private boolean closed;

    private Subscriber(long conversationId, long memberId, SseEmitter emitter) {
      this.conversationId = conversationId;
      this.memberId = memberId;
      this.emitter = emitter;
    }

    private long conversationId() {
      return conversationId;
    }

    private long memberId() {
      return memberId;
    }

    private synchronized boolean send(SseEmitter.SseEventBuilder event) {
      if (closed) {
        return false;
      }
      try {
        emitter.send(event);
        return true;
      } catch (IOException | IllegalStateException ex) {
        closed = true;
        return false;
      }
    }

    private synchronized void completeQuietly() {
      closed = true;
      try {
        emitter.complete();
      } catch (IllegalStateException ignored) {
        // Emitter is already completed or closed by the servlet container.
      }
    }
  }
}
