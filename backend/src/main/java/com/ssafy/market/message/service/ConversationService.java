package com.ssafy.market.message.service;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.common.response.PageResponse;
import com.ssafy.market.common.web.ServerTime;
import com.ssafy.market.message.domain.ConversationPerspective;
import com.ssafy.market.message.domain.ConversationRecord;
import com.ssafy.market.message.domain.NewConversation;
import com.ssafy.market.message.domain.TradePostConversationContext;
import com.ssafy.market.message.domain.TradeReservationSnapshot;
import com.ssafy.market.message.dto.response.ConversationDetailResponse;
import com.ssafy.market.message.dto.response.ConversationFileRefResponse;
import com.ssafy.market.message.dto.response.ConversationMemberResponse;
import com.ssafy.market.message.dto.response.ConversationMessageResponse;
import com.ssafy.market.message.dto.response.ConversationPostResponse;
import com.ssafy.market.message.dto.response.ConversationReservationResponse;
import com.ssafy.market.message.dto.response.ConversationSummaryResponse;
import com.ssafy.market.message.error.MessageErrorCode;
import com.ssafy.market.message.mapper.ConversationMapper;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("!bootstrap")
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class ConversationService {

  private static final Pattern POSITIVE_ID_PATTERN = Pattern.compile("^[1-9][0-9]*$");
  private static final int DEFAULT_PAGE = 1;
  private static final int DEFAULT_SIZE = 20;
  private static final int MAX_SIZE = 100;
  private static final int MAX_QUERY_LENGTH = 100;

  private final ConversationMapper conversationMapper;

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public ConversationCreateResult createOrGetConversation(long requesterId, String rawPostId) {
    long postId = parsePositiveId(rawPostId, "post_id");
    TradePostConversationContext post = findTradePostContextOrThrow(postId);

    if (post.authorId() == requesterId) {
      throw new ApiException(CommonErrorCode.OWN_POST);
    }

    Optional<Long> existingId = findExistingConversationId(postId, requesterId);
    if (existingId.isPresent()) {
      return new ConversationCreateResult(
          loadDetailForParticipant(existingId.get(), requesterId), false);
    }

    if (post.isClosedForNewConversation()) {
      throw new ApiException(MessageErrorCode.TRADE_CLOSED);
    }

    NewConversation newConversation = new NewConversation(postId, requesterId);
    try {
      conversationMapper.insertConversation(newConversation);
    } catch (DuplicateKeyException ex) {
      Long racedId =
          findExistingConversationId(postId, requesterId)
              .orElseThrow(() ->
                  new ApiException(
                      CommonErrorCode.SERVICE_UNAVAILABLE, "대화방을 불러올 수 없습니다. 잠시 후 다시 시도해 주세요."));
      return new ConversationCreateResult(loadDetailForParticipant(racedId, requesterId), false);
    } catch (DataAccessException ex) {
      throw new ApiException(
          CommonErrorCode.SERVICE_UNAVAILABLE, "대화방을 생성할 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }

    return new ConversationCreateResult(
        loadDetailForParticipant(newConversation.getId(), requesterId), true);
  }

  public PageResponse<ConversationSummaryResponse> getMyConversations(
      long memberId,
      String rawPerspective,
      String rawPostId,
      String rawQuery,
      Integer rawPage,
      Integer rawSize) {
    ConversationPerspective perspective = parsePerspective(rawPerspective);
    Long postId = parseOptionalPositiveId(rawPostId, "post_id");
    String queryPattern = normalizeSearchPattern(rawQuery);
    int page = normalizePage(rawPage);
    int size = normalizeSize(rawSize);

    if (perspective == ConversationPerspective.AUTHOR && postId != null) {
      TradePostConversationContext post = findTradePostContextOrThrow(postId);
      if (post.authorId() != memberId) {
        throw new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND);
      }
    }

    long offsetLong = (long) (page - 1) * size;
    if (offsetLong > Integer.MAX_VALUE) {
      return new PageResponse<>(List.of(), page, size, false);
    }
    int offset = (int) offsetLong;
    int fetchLimit = size + 1;

    List<ConversationRecord> records;
    try {
      if (perspective == ConversationPerspective.AUTHOR) {
        records =
            conversationMapper.findConversationsByAuthor(
                memberId, postId, queryPattern, fetchLimit, offset);
      } else {
        records =
            conversationMapper.findConversationsByRequester(
                memberId, postId, queryPattern, fetchLimit, offset);
      }
    } catch (DataAccessException ex) {
      throw new ApiException(
          CommonErrorCode.SERVICE_UNAVAILABLE, "대화방 목록을 불러올 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }

    boolean hasNext = records.size() > size;
    List<ConversationRecord> pageRecords = hasNext ? records.subList(0, size) : records;
    List<ConversationSummaryResponse> items =
        pageRecords.stream().map(record -> toSummary(record, memberId)).toList();

    return new PageResponse<>(items, page, size, hasNext);
  }

  public ConversationDetailResponse getConversationDetail(long memberId, String rawConversationId) {
    long conversationId = parsePositiveId(rawConversationId, "conversation_id");
    return loadDetailForParticipant(conversationId, memberId);
  }

  private ConversationDetailResponse loadDetailForParticipant(long conversationId, long viewerId) {
    ConversationRecord record;
    try {
      record =
          conversationMapper
              .findConversationDetail(conversationId, viewerId)
              .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));
    } catch (DataAccessException ex) {
      throw new ApiException(
          CommonErrorCode.SERVICE_UNAVAILABLE, "대화방 정보를 불러올 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }

    boolean isAuthor = record.authorId() == viewerId;
    boolean isRequester = record.requesterId() == viewerId;
    if (!isAuthor && !isRequester) {
      throw new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND);
    }

    Optional<TradeReservationSnapshot> reservationSnapshot = Optional.empty();
    if (!"AVAILABLE".equals(record.postStatus())) {
      try {
        reservationSnapshot = conversationMapper.findCurrentReservationByPostId(record.postId());
      } catch (DataAccessException ex) {
        throw new ApiException(
            CommonErrorCode.SERVICE_UNAVAILABLE, "예약 정보를 불러올 수 없습니다. 잠시 후 다시 시도해 주세요.");
      }
    }

    ConversationReservationResponse reservationResponse =
        toReservationResponse(record, reservationSnapshot.orElse(null));

    boolean postEditableForReservation = isAuthor && record.postDeletedAt() == null;
    boolean activeForThisConversation =
        reservationSnapshot.isPresent()
            && "RESERVED".equals(reservationSnapshot.get().status())
            && reservationSnapshot.get().reservedMemberId() == record.requesterId();

    boolean canConfirm =
        postEditableForReservation
            && "AVAILABLE".equals(record.postStatus())
            && reservationSnapshot.isEmpty();
    boolean canCancel =
        postEditableForReservation
            && "RESERVED".equals(record.postStatus())
            && activeForThisConversation;
    boolean canComplete =
        postEditableForReservation
            && "RESERVED".equals(record.postStatus())
            && activeForThisConversation;

    long seenSequence = isAuthor ? record.authorSeenSequence() : record.requesterSeenSequence();

    return new ConversationDetailResponse(
        String.valueOf(record.id()),
        toPostResponse(record),
        toOtherMember(record, isAuthor),
        toLastMessage(record),
        formatUtc(record.lastMessageAt()),
        record.newMessageCount(),
        String.valueOf(seenSequence),
        String.valueOf(record.lastSequence()),
        true,
        canConfirm,
        canCancel,
        canComplete,
        reservationResponse);
  }

  private TradePostConversationContext findTradePostContextOrThrow(long postId) {
    try {
      return conversationMapper
          .findTradePostContext(postId)
          .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));
    } catch (DataAccessException ex) {
      throw new ApiException(
          CommonErrorCode.SERVICE_UNAVAILABLE, "거래글 정보를 불러올 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }
  }

  private Optional<Long> findExistingConversationId(long postId, long requesterId) {
    try {
      return conversationMapper.findConversationIdByPostAndRequester(postId, requesterId);
    } catch (DataAccessException ex) {
      throw new ApiException(
          CommonErrorCode.SERVICE_UNAVAILABLE, "대화방 정보를 불러올 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }
  }

  private ConversationSummaryResponse toSummary(ConversationRecord record, long viewerId) {
    boolean isAuthor = record.authorId() == viewerId;
    return new ConversationSummaryResponse(
        String.valueOf(record.id()),
        toPostResponse(record),
        toOtherMember(record, isAuthor),
        toLastMessage(record),
        formatUtc(record.lastMessageAt()),
        record.newMessageCount());
  }

  private ConversationPostResponse toPostResponse(ConversationRecord record) {
    ConversationFileRefResponse repImage = null;
    if (record.repImageId() != null) {
      repImage =
          new ConversationFileRefResponse(
              String.valueOf(record.repImageId()),
              record.repImagePurpose(),
              record.repImageMimeType(),
              record.repImageByteSize(),
              "/api/v1/files/" + record.repImageId() + "/content",
              formatUtc(record.repImageCreatedAt()));
    }
    return new ConversationPostResponse(
        String.valueOf(record.postId()),
        record.postTitle(),
        record.postTradeType(),
        record.postPrice(),
        record.postStatus(),
        record.postDeletedAt() != null,
        repImage);
  }

  private ConversationMemberResponse toOtherMember(ConversationRecord record, boolean isAuthor) {
    if (isAuthor) {
      return new ConversationMemberResponse(
          String.valueOf(record.requesterId()), record.requesterNickname());
    }
    return new ConversationMemberResponse(
        String.valueOf(record.authorId()), record.authorNickname());
  }

  private ConversationMessageResponse toLastMessage(ConversationRecord record) {
    if (record.lastMessageId() == null) {
      return null;
    }
    ConversationMemberResponse sender = null;
    if (record.lastMessageSenderId() != null) {
      sender =
          new ConversationMemberResponse(
              String.valueOf(record.lastMessageSenderId()), record.lastMessageSenderNickname());
    }
    return new ConversationMessageResponse(
        String.valueOf(record.lastMessageId()),
        String.valueOf(record.id()),
        record.lastMessageKind(),
        sender,
        String.valueOf(record.lastMessageSequenceNo()),
        record.lastMessageBody(),
        record.lastMessageSystemEvent(),
        formatUtc(record.lastMessageCreatedAt()));
  }

  private ConversationReservationResponse toReservationResponse(
      ConversationRecord record, TradeReservationSnapshot snapshot) {
    if (snapshot == null) {
      return null;
    }
    if (snapshot.reservedMemberId() == record.requesterId()) {
      return new ConversationReservationResponse(
          String.valueOf(snapshot.id()),
          String.valueOf(snapshot.postId()),
          ConversationReservationResponse.SCOPE_THIS_CONVERSATION,
          new ConversationMemberResponse(
              String.valueOf(snapshot.reservedMemberId()), snapshot.reservedMemberNickname()),
          snapshot.status(),
          formatUtc(snapshot.createdAt()),
          formatUtc(snapshot.endedAt()));
    }
    return ConversationReservationResponse.other(snapshot.postId(), snapshot.status());
  }

  private ConversationPerspective parsePerspective(String rawPerspective) {
    if (rawPerspective == null || rawPerspective.trim().isEmpty()) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          CommonErrorCode.INVALID_INPUT.defaultMessage(),
          List.of(new FieldErrorItem("perspective", "REQUIRED", "필수 입력값입니다.")));
    }
    try {
      return ConversationPerspective.valueOf(rawPerspective.trim());
    } catch (IllegalArgumentException ex) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          CommonErrorCode.INVALID_INPUT.defaultMessage(),
          List.of(
              new FieldErrorItem("perspective", "INVALID_VALUE", "AUTHOR 또는 REQUESTER를 입력해 주세요.")));
    }
  }

  private Long parseOptionalPositiveId(String rawValue, String fieldName) {
    if (rawValue == null || rawValue.trim().isEmpty()) {
      return null;
    }
    return parsePositiveId(rawValue.trim(), fieldName);
  }

  private long parsePositiveId(String rawValue, String fieldName) {
    if (rawValue == null || !POSITIVE_ID_PATTERN.matcher(rawValue).matches()) {
      throw invalidId(fieldName);
    }
    try {
      return Long.parseLong(rawValue);
    } catch (NumberFormatException ex) {
      throw invalidId(fieldName);
    }
  }

  private ApiException invalidId(String fieldName) {
    return new ApiException(
        CommonErrorCode.INVALID_INPUT,
        CommonErrorCode.INVALID_INPUT.defaultMessage(),
        List.of(new FieldErrorItem(fieldName, "INVALID_FORMAT", "양의 정수 ID를 입력해 주세요.")));
  }

  private String normalizeSearchPattern(String rawQuery) {
    if (rawQuery == null) {
      return null;
    }
    String trimmed = rawQuery.trim();
    if (trimmed.isEmpty()) {
      return null;
    }
    if (trimmed.codePointCount(0, trimmed.length()) > MAX_QUERY_LENGTH) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          CommonErrorCode.INVALID_INPUT.defaultMessage(),
          List.of(new FieldErrorItem("q", "INVALID_LENGTH", "검색어는 100자 이하로 입력해 주세요.")));
    }
    String escaped = trimmed.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    return "%" + escaped + "%";
  }

  private int normalizePage(Integer rawPage) {
    int page = rawPage == null ? DEFAULT_PAGE : rawPage;
    if (page < 1) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          CommonErrorCode.INVALID_INPUT.defaultMessage(),
          List.of(new FieldErrorItem("page", "OUT_OF_RANGE", "page는 1 이상이어야 합니다.")));
    }
    return page;
  }

  private int normalizeSize(Integer rawSize) {
    int size = rawSize == null ? DEFAULT_SIZE : rawSize;
    if (size < 1 || size > MAX_SIZE) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          CommonErrorCode.INVALID_INPUT.defaultMessage(),
          List.of(new FieldErrorItem("size", "OUT_OF_RANGE", "size는 1에서 100 사이여야 합니다.")));
    }
    return size;
  }

  private String formatUtc(LocalDateTime dateTime) {
    if (dateTime == null) {
      return null;
    }
    return ServerTime.format(dateTime.toInstant(ZoneOffset.UTC));
  }
}
