package com.ssafy.market.trade.service;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.auth.security.MemberRoleMapper;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.common.web.ServerTime;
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
import com.ssafy.market.trade.dto.request.TradeReservationConfirmRequest;
import com.ssafy.market.trade.dto.response.TradeMemberResponse;
import com.ssafy.market.trade.dto.response.TradeReservationActionResponse;
import com.ssafy.market.trade.dto.response.TradeReservationConfirmResponse;
import com.ssafy.market.trade.dto.response.TradeReservationResponse;
import com.ssafy.market.trade.dto.response.TradeSystemMessageResponse;
import com.ssafy.market.trade.error.TradeErrorCode;
import com.ssafy.market.trade.mapper.TradePostMapper;
import com.ssafy.market.trade.mapper.TradeReservationMapper;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

@Service
@Profile("!bootstrap")
@RequiredArgsConstructor
public class TradeReservationService {

  private static final Pattern POSITIVE_ID_PATTERN = Pattern.compile("^[1-9][0-9]*$");
  private static final String SYSTEM_KIND = "SYSTEM";
  private static final String SYSTEM_EVENT_RESERVED = "RESERVED";
  private static final String SYSTEM_BODY_RESERVED = "거래가 예약되었습니다.";
  private static final String SYSTEM_EVENT_CANCELLED = "CANCELLED";
  private static final String SYSTEM_BODY_CANCELLED = "거래 예약이 취소되었습니다.";
  private static final String SYSTEM_EVENT_COMPLETED = "COMPLETED";
  private static final String SYSTEM_BODY_COMPLETED = "거래가 완료되었습니다.";

  private final TradePostMapper tradePostMapper;
  private final TradeReservationMapper tradeReservationMapper;
  private final MemberRoleMapper memberRoleMapper;
  private final Clock clock;
  private final ConversationStreamPublisher streamPublisher;

  /**
   * TRADE-08: 실제 대화 상대 거래 확정과 단일 예약 생성.
   *
   * <p>글 → 예약 → 대화 순서로 행 잠금을 획득하고, 최신 예약 이력 ID 선행조건과 대화 상대 자격을 검사한다. 예상 이력 다음 예약이 이미 존재할 때 같은 대화이면
   * 기존 예약·시스템 안내와 현재 글 상태를 200으로 반환하고, 다른 대화이면 409 충돌을 반환한다.
   */
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public TradeReservationConfirmResult confirmReservation(
      AuthenticatedMember member, String rawPostId, TradeReservationConfirmRequest request) {
    long postId = parsePositivePostId(rawPostId);
    ValidatedConfirmInput input = validateRequest(request);

    TradePostLockRow lockedPost =
        tradePostMapper
            .lockTradePostById(postId)
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));
    if (lockedPost.authorId() != member.id() || lockedPost.deletedAt() != null) {
      throw new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND);
    }

    List<TradeReservationRow> reservations =
        tradeReservationMapper.lockReservationsByPostId(postId);

    ConversationLockRow lockedConversation =
        tradeReservationMapper
            .lockConversationById(input.conversationId())
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));
    if (lockedConversation.postId() != postId) {
      throw new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND);
    }
    if (lockedConversation.requesterId() == member.id()) {
      throw new ApiException(CommonErrorCode.STATE_CONFLICT, "본인과의 대화는 거래 확정할 수 없습니다.");
    }
    String requesterRole =
        memberRoleMapper.findCurrentRole(lockedConversation.requesterId()).orElse(null);
    if (!MemberRole.MEMBER.name().equals(requesterRole)) {
      throw new ApiException(CommonErrorCode.STATE_CONFLICT, "일반 회원 상대와만 거래를 확정할 수 있습니다.");
    }

    Long latestReservationId = reservations.isEmpty() ? null : reservations.getLast().id();
    Long expectedId = input.expectedLatestReservationId();

    if (!Objects.equals(expectedId, latestReservationId)) {
      TradeReservationRow nextReservation = findNextReservationAfter(reservations, expectedId);
      if (nextReservation.reservedMemberId() == lockedConversation.requesterId()) {
        return buildIdempotentReplayResult(lockedPost, lockedConversation.id(), nextReservation);
      }
      if (lockedPost.status() == TradeStatus.RESERVED) {
        throw new ApiException(TradeErrorCode.ALREADY_RESERVED);
      }
      if (lockedPost.status() == TradeStatus.COMPLETED) {
        throw new ApiException(CommonErrorCode.STATE_CONFLICT);
      }
      throw new ApiException(TradeErrorCode.RESERVATION_PRECONDITION_FAILED);
    }

    if (lockedPost.status() == TradeStatus.RESERVED) {
      throw new ApiException(TradeErrorCode.ALREADY_RESERVED);
    }
    if (lockedPost.status() != TradeStatus.AVAILABLE) {
      throw new ApiException(CommonErrorCode.STATE_CONFLICT);
    }
    boolean hasActiveReservation =
        reservations.stream().anyMatch(row -> row.status() == TradeReservationStatus.RESERVED);
    if (hasActiveReservation) {
      throw new ApiException(TradeErrorCode.ALREADY_RESERVED);
    }

    String requesterNickname =
        tradeReservationMapper
            .findMemberNicknameById(lockedConversation.requesterId())
            .orElseThrow(() -> new ApiException(CommonErrorCode.INTERNAL_ERROR));

    LocalDateTime now = utcNow();
    int postUpdated = tradeReservationMapper.markPostReserved(postId, now);
    if (postUpdated != 1) {
      throw new ApiException(TradeErrorCode.ALREADY_RESERVED);
    }

    NewTradeReservationCommand reservationCommand =
        new NewTradeReservationCommand(postId, lockedConversation.requesterId(), now);
    int reservationInserted = tradeReservationMapper.insertReservation(reservationCommand);
    if (reservationInserted != 1 || reservationCommand.getId() == null) {
      throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
    }

    long nextSequence = lockedConversation.lastSequence() + 1L;
    NewSystemMessageCommand messageCommand =
        new NewSystemMessageCommand(
            lockedConversation.id(),
            reservationCommand.getId(),
            SYSTEM_EVENT_RESERVED,
            nextSequence,
            SYSTEM_BODY_RESERVED,
            now);
    int messageInserted = tradeReservationMapper.insertSystemMessage(messageCommand);
    if (messageInserted != 1 || messageCommand.getId() == null) {
      throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
    }

    int conversationUpdated =
        tradeReservationMapper.advanceConversationLastMessage(
            lockedConversation.id(), nextSequence, now);
    if (conversationUpdated != 1) {
      throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
    }

    String formattedNow = formatUtc(now);
    TradeReservationResponse reservationResponse =
        new TradeReservationResponse(
            Long.toString(reservationCommand.getId()),
            Long.toString(postId),
            new TradeMemberResponse(
                Long.toString(lockedConversation.requesterId()), requesterNickname),
            TradeReservationStatus.RESERVED.name(),
            formattedNow,
            null);
    TradeSystemMessageResponse systemMessageResponse =
        new TradeSystemMessageResponse(
            Long.toString(messageCommand.getId()),
            Long.toString(lockedConversation.id()),
            SYSTEM_KIND,
            null,
            Long.toString(nextSequence),
            SYSTEM_BODY_RESERVED,
            formattedNow,
            SYSTEM_EVENT_RESERVED);
    streamPublisher.publishAfterCommit(
        StreamMessagePayload.system(
            messageCommand.getId(),
            lockedConversation.id(),
            nextSequence,
            SYSTEM_BODY_RESERVED,
            SYSTEM_EVENT_RESERVED,
            formattedNow));
    TradeReservationConfirmResponse response =
        new TradeReservationConfirmResponse(
            reservationResponse, TradeStatus.RESERVED.name(), systemMessageResponse);
    return new TradeReservationConfirmResult(response, true);
  }

  /**
   * TRADE-09: 거래 예약 취소.
   *
   * <p>글 → 예약 → 대화 순서로 행 잠금을 획득하고, 작성자 소유의 활성 예약만 취소하여 {@code cancelled_by}·{@code ended_at}·글
   * {@code AVAILABLE}·{@code CANCELLED} 시스템 안내를 단일 트랜잭션으로 저장한다. 이미 취소된 예약의 재요청은 기존 예약·시스템 안내와 현재 글
   * 상태(후속 예약이 생겼으면 {@code RESERVED}/{@code COMPLETED})를 그대로 반환한다.
   */
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public TradeReservationActionResponse cancelReservation(
      AuthenticatedMember member, String rawReservationId) {
    long reservationId = parsePositiveReservationId(rawReservationId);
    LockedReservationContext context = lockAuthorReservationContext(member, reservationId);
    TradePostLockRow lockedPost = context.lockedPost();
    TradeReservationRow targetReservation = context.targetReservation();
    ConversationLockRow lockedConversation = context.lockedConversation();

    if (targetReservation.status() == TradeReservationStatus.CANCELLED) {
      return buildIdempotentActionResponse(
          lockedPost, lockedConversation.id(), targetReservation, SYSTEM_EVENT_CANCELLED);
    }
    if (targetReservation.status() == TradeReservationStatus.COMPLETED) {
      throw new ApiException(TradeErrorCode.RESERVATION_ALREADY_COMPLETED);
    }
    if (lockedPost.status() != TradeStatus.RESERVED) {
      throw new ApiException(CommonErrorCode.STATE_CONFLICT);
    }

    String reservedMemberNickname =
        tradeReservationMapper
            .findMemberNicknameById(targetReservation.reservedMemberId())
            .orElseThrow(() -> new ApiException(CommonErrorCode.INTERNAL_ERROR));

    LocalDateTime now = utcNow();
    int reservationUpdated =
        tradeReservationMapper.markReservationCancelled(reservationId, member.id(), now);
    if (reservationUpdated != 1) {
      throw new ApiException(CommonErrorCode.STATE_CONFLICT);
    }

    int postUpdated = tradeReservationMapper.markPostAvailable(lockedPost.id(), now);
    if (postUpdated != 1) {
      throw new ApiException(CommonErrorCode.STATE_CONFLICT);
    }

    TradeSystemMessageResponse systemMessageResponse =
        appendSystemMessage(
            lockedConversation, reservationId, SYSTEM_EVENT_CANCELLED, SYSTEM_BODY_CANCELLED, now);

    TradeReservationResponse reservationResponse =
        new TradeReservationResponse(
            Long.toString(targetReservation.id()),
            Long.toString(targetReservation.postId()),
            new TradeMemberResponse(
                Long.toString(targetReservation.reservedMemberId()), reservedMemberNickname),
            TradeReservationStatus.CANCELLED.name(),
            formatUtc(targetReservation.createdAt()),
            formatUtc(now));
    return new TradeReservationActionResponse(
        reservationResponse, TradeStatus.AVAILABLE.name(), systemMessageResponse);
  }

  /**
   * TRADE-10: 직거래 완료.
   *
   * <p>글 → 예약 → 대화 순서로 행 잠금을 획득하고, 작성자 소유의 활성 예약과 글을 되돌릴 수 없는 {@code COMPLETED} 상태로 전환하며 {@code
   * COMPLETED} 시스템 안내를 단일 트랜잭션으로 저장한다. 이미 완료된 예약의 재요청은 기존 예약·시스템 안내를 반환하고, 취소된 예약에 대한 완료 요청은 거부한다.
   */
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public TradeReservationActionResponse completeReservation(
      AuthenticatedMember member, String rawReservationId) {
    long reservationId = parsePositiveReservationId(rawReservationId);
    LockedReservationContext context = lockAuthorReservationContext(member, reservationId);
    TradePostLockRow lockedPost = context.lockedPost();
    TradeReservationRow targetReservation = context.targetReservation();
    ConversationLockRow lockedConversation = context.lockedConversation();

    if (targetReservation.status() == TradeReservationStatus.COMPLETED) {
      return buildIdempotentActionResponse(
          lockedPost, lockedConversation.id(), targetReservation, SYSTEM_EVENT_COMPLETED);
    }
    if (targetReservation.status() == TradeReservationStatus.CANCELLED) {
      throw new ApiException(TradeErrorCode.RESERVATION_CANCELLED);
    }
    if (lockedPost.status() != TradeStatus.RESERVED) {
      throw new ApiException(CommonErrorCode.STATE_CONFLICT);
    }

    String reservedMemberNickname =
        tradeReservationMapper
            .findMemberNicknameById(targetReservation.reservedMemberId())
            .orElseThrow(() -> new ApiException(CommonErrorCode.INTERNAL_ERROR));

    LocalDateTime now = utcNow();
    int reservationUpdated = tradeReservationMapper.markReservationCompleted(reservationId, now);
    if (reservationUpdated != 1) {
      throw new ApiException(CommonErrorCode.STATE_CONFLICT);
    }

    int postUpdated = tradeReservationMapper.markPostCompleted(lockedPost.id(), now);
    if (postUpdated != 1) {
      throw new ApiException(CommonErrorCode.STATE_CONFLICT);
    }

    TradeSystemMessageResponse systemMessageResponse =
        appendSystemMessage(
            lockedConversation, reservationId, SYSTEM_EVENT_COMPLETED, SYSTEM_BODY_COMPLETED, now);

    TradeReservationResponse reservationResponse =
        new TradeReservationResponse(
            Long.toString(targetReservation.id()),
            Long.toString(targetReservation.postId()),
            new TradeMemberResponse(
                Long.toString(targetReservation.reservedMemberId()), reservedMemberNickname),
            TradeReservationStatus.COMPLETED.name(),
            formatUtc(targetReservation.createdAt()),
            formatUtc(now));
    return new TradeReservationActionResponse(
        reservationResponse, TradeStatus.COMPLETED.name(), systemMessageResponse);
  }

  private LockedReservationContext lockAuthorReservationContext(
      AuthenticatedMember member, long reservationId) {
    long postId =
        tradeReservationMapper
            .findPostIdByReservationId(reservationId)
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));

    TradePostLockRow lockedPost =
        tradePostMapper
            .lockTradePostById(postId)
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));
    if (lockedPost.authorId() != member.id() || lockedPost.deletedAt() != null) {
      throw new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND);
    }

    List<TradeReservationRow> reservations =
        tradeReservationMapper.lockReservationsByPostId(postId);
    TradeReservationRow targetReservation =
        reservations.stream()
            .filter(row -> row.id() == reservationId)
            .findFirst()
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));

    ConversationLockRow lockedConversation =
        tradeReservationMapper
            .lockConversationByPostAndRequester(postId, targetReservation.reservedMemberId())
            .orElseThrow(() -> new ApiException(CommonErrorCode.INTERNAL_ERROR));

    return new LockedReservationContext(lockedPost, targetReservation, lockedConversation);
  }

  private TradeSystemMessageResponse appendSystemMessage(
      ConversationLockRow lockedConversation,
      long reservationId,
      String systemEvent,
      String body,
      LocalDateTime now) {
    long nextSequence = lockedConversation.lastSequence() + 1L;
    NewSystemMessageCommand messageCommand =
        new NewSystemMessageCommand(
            lockedConversation.id(), reservationId, systemEvent, nextSequence, body, now);
    int messageInserted = tradeReservationMapper.insertSystemMessage(messageCommand);
    if (messageInserted != 1 || messageCommand.getId() == null) {
      throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
    }

    int conversationUpdated =
        tradeReservationMapper.advanceConversationLastMessage(
            lockedConversation.id(), nextSequence, now);
    if (conversationUpdated != 1) {
      throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
    }

    String formattedNow = formatUtc(now);
    streamPublisher.publishAfterCommit(
        StreamMessagePayload.system(
            messageCommand.getId(),
            lockedConversation.id(),
            nextSequence,
            body,
            systemEvent,
            formattedNow));

    return new TradeSystemMessageResponse(
        Long.toString(messageCommand.getId()),
        Long.toString(lockedConversation.id()),
        SYSTEM_KIND,
        null,
        Long.toString(nextSequence),
        body,
        formattedNow,
        systemEvent);
  }

  private TradeReservationActionResponse buildIdempotentActionResponse(
      TradePostLockRow lockedPost,
      long conversationId,
      TradeReservationRow existingReservation,
      String systemEvent) {
    SystemMessageRow existingMessage =
        tradeReservationMapper
            .findSystemMessage(conversationId, existingReservation.id(), systemEvent)
            .orElseThrow(() -> new ApiException(CommonErrorCode.INTERNAL_ERROR));
    String reservedMemberNickname =
        tradeReservationMapper
            .findMemberNicknameById(existingReservation.reservedMemberId())
            .orElseThrow(() -> new ApiException(CommonErrorCode.INTERNAL_ERROR));

    TradeReservationResponse reservationResponse =
        new TradeReservationResponse(
            Long.toString(existingReservation.id()),
            Long.toString(existingReservation.postId()),
            new TradeMemberResponse(
                Long.toString(existingReservation.reservedMemberId()), reservedMemberNickname),
            existingReservation.status().name(),
            formatUtc(existingReservation.createdAt()),
            formatUtc(existingReservation.endedAt()));
    TradeSystemMessageResponse systemMessageResponse =
        new TradeSystemMessageResponse(
            Long.toString(existingMessage.id()),
            Long.toString(existingMessage.conversationId()),
            existingMessage.kind(),
            null,
            Long.toString(existingMessage.sequenceNo()),
            existingMessage.body(),
            formatUtc(existingMessage.createdAt()),
            existingMessage.systemEvent());
    return new TradeReservationActionResponse(
        reservationResponse, lockedPost.status().name(), systemMessageResponse);
  }

  private TradeReservationRow findNextReservationAfter(
      List<TradeReservationRow> reservations, Long expectedId) {
    if (expectedId == null) {
      return reservations.getFirst();
    }
    for (int i = 0; i < reservations.size(); i++) {
      if (reservations.get(i).id() == expectedId) {
        return reservations.get(i + 1);
      }
    }
    throw new ApiException(TradeErrorCode.RESERVATION_PRECONDITION_FAILED);
  }

  private TradeReservationConfirmResult buildIdempotentReplayResult(
      TradePostLockRow lockedPost, long conversationId, TradeReservationRow existingReservation) {
    SystemMessageRow existingMessage =
        tradeReservationMapper
            .findSystemMessage(conversationId, existingReservation.id(), SYSTEM_EVENT_RESERVED)
            .orElseThrow(() -> new ApiException(CommonErrorCode.INTERNAL_ERROR));
    String reservedMemberNickname =
        tradeReservationMapper
            .findMemberNicknameById(existingReservation.reservedMemberId())
            .orElseThrow(() -> new ApiException(CommonErrorCode.INTERNAL_ERROR));

    TradeReservationResponse reservationResponse =
        new TradeReservationResponse(
            Long.toString(existingReservation.id()),
            Long.toString(existingReservation.postId()),
            new TradeMemberResponse(
                Long.toString(existingReservation.reservedMemberId()), reservedMemberNickname),
            existingReservation.status().name(),
            formatUtc(existingReservation.createdAt()),
            formatUtc(existingReservation.endedAt()));
    TradeSystemMessageResponse systemMessageResponse =
        new TradeSystemMessageResponse(
            Long.toString(existingMessage.id()),
            Long.toString(existingMessage.conversationId()),
            existingMessage.kind(),
            null,
            Long.toString(existingMessage.sequenceNo()),
            existingMessage.body(),
            formatUtc(existingMessage.createdAt()),
            existingMessage.systemEvent());
    TradeReservationConfirmResponse response =
        new TradeReservationConfirmResponse(
            reservationResponse, lockedPost.status().name(), systemMessageResponse);
    return new TradeReservationConfirmResult(response, false);
  }

  private ValidatedConfirmInput validateRequest(TradeReservationConfirmRequest request) {
    if (request == null) {
      throw new ApiException(CommonErrorCode.INVALID_INPUT, "거래 확정 요청 값을 확인해 주세요.");
    }

    List<FieldErrorItem> errors = new ArrayList<>();
    Long conversationId =
        validateRequiredPositiveId(
            request.isConversationIdPresent(),
            request.getConversationId(),
            "conversation_id",
            errors);
    Long expectedLatestReservationId =
        validateRequiredNullablePositiveId(
            request.isExpectedLatestReservationIdPresent(),
            request.getExpectedLatestReservationId(),
            "expected_latest_reservation_id",
            errors);

    if (!errors.isEmpty()) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT, "거래 확정 요청 값을 확인해 주세요.", List.copyOf(errors));
    }

    return new ValidatedConfirmInput(conversationId, expectedLatestReservationId);
  }

  private Long validateRequiredPositiveId(
      boolean present, JsonNode node, String fieldName, List<FieldErrorItem> errors) {
    if (!present || node == null || node.isNull()) {
      errors.add(new FieldErrorItem(fieldName, "REQUIRED", fieldName + " 항목은 필수입니다."));
      return null;
    }
    return parsePositiveIdNode(node, fieldName, errors);
  }

  private Long validateRequiredNullablePositiveId(
      boolean present, JsonNode node, String fieldName, List<FieldErrorItem> errors) {
    if (!present) {
      errors.add(new FieldErrorItem(fieldName, "REQUIRED", fieldName + " 항목은 필수입니다."));
      return null;
    }
    if (node == null || node.isNull()) {
      return null;
    }
    return parsePositiveIdNode(node, fieldName, errors);
  }

  private Long parsePositiveIdNode(JsonNode node, String fieldName, List<FieldErrorItem> errors) {
    if (!node.isString()) {
      errors.add(new FieldErrorItem(fieldName, "INVALID_FORMAT", "양의 정수 문자열 ID를 입력해 주세요."));
      return null;
    }
    String trimmed = node.stringValue().trim();
    if (trimmed.isEmpty() || !POSITIVE_ID_PATTERN.matcher(trimmed).matches()) {
      errors.add(new FieldErrorItem(fieldName, "INVALID_FORMAT", "양의 정수 문자열 ID를 입력해 주세요."));
      return null;
    }
    try {
      return Long.parseLong(trimmed);
    } catch (NumberFormatException ex) {
      errors.add(new FieldErrorItem(fieldName, "INVALID_FORMAT", "허용 범위를 벗어난 ID입니다."));
      return null;
    }
  }

  private long parsePositivePostId(String rawPostId) {
    return parsePositivePathId(rawPostId, "post_id");
  }

  private long parsePositiveReservationId(String rawReservationId) {
    return parsePositivePathId(rawReservationId, "reservation_id");
  }

  private long parsePositivePathId(String rawId, String fieldName) {
    if (rawId == null || rawId.isBlank()) {
      throw invalidPathId(fieldName, fieldName + "를 입력해 주세요.");
    }
    String trimmed = rawId.trim();
    if (!POSITIVE_ID_PATTERN.matcher(trimmed).matches()) {
      throw invalidPathId(fieldName, "양의 정수 ID를 입력해 주세요.");
    }
    try {
      return Long.parseLong(trimmed);
    } catch (NumberFormatException ex) {
      throw invalidPathId(fieldName, "허용 범위를 벗어난 ID입니다.");
    }
  }

  private ApiException invalidPathId(String fieldName, String message) {
    return new ApiException(
        CommonErrorCode.INVALID_INPUT,
        CommonErrorCode.INVALID_INPUT.defaultMessage(),
        List.of(new FieldErrorItem(fieldName, "INVALID_FORMAT", message)));
  }

  private LocalDateTime utcNow() {
    return LocalDateTime.ofInstant(clock.instant().truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
  }

  private String formatUtc(LocalDateTime dateTime) {
    if (dateTime == null) {
      return null;
    }
    return ServerTime.format(dateTime.toInstant(ZoneOffset.UTC));
  }

  private record ValidatedConfirmInput(long conversationId, Long expectedLatestReservationId) {}

  private record LockedReservationContext(
      TradePostLockRow lockedPost,
      TradeReservationRow targetReservation,
      ConversationLockRow lockedConversation) {}
}
