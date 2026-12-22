package com.ssafy.market.trade.service;

import com.ssafy.market.common.dto.FileSummaryResponse;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.common.response.PageResponse;
import com.ssafy.market.common.web.ServerTime;
import com.ssafy.market.meta.dto.response.RegionResponse;
import com.ssafy.market.meta.service.RegionService;
import com.ssafy.market.trade.domain.MyTradeHistoryRow;
import com.ssafy.market.trade.domain.MyTradePostRow;
import com.ssafy.market.trade.domain.TradePerspective;
import com.ssafy.market.trade.domain.TradeReservationStatus;
import com.ssafy.market.trade.domain.TradeStatus;
import com.ssafy.market.trade.dto.response.MyTradePostResponse;
import com.ssafy.market.trade.dto.response.MyTradePostSummaryResponse;
import com.ssafy.market.trade.dto.response.MyTradeResponse;
import com.ssafy.market.trade.dto.response.TradeMemberResponse;
import com.ssafy.market.trade.dto.response.TradeReservationResponse;
import com.ssafy.market.trade.mapper.MyTradeMapper;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("!bootstrap")
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class MyTradeService {

  private static final int MAX_QUERY_LENGTH = 100;
  private static final int DEFAULT_PAGE = 1;
  private static final int DEFAULT_SIZE = 20;
  private static final int MAX_SIZE = 100;

  private final MyTradeMapper myTradeMapper;
  private final RegionService regionService;

  /** TRADE-06: 내 판매·나눔 글 목록 조회 (본인 미삭제 글만, 최근 등록순, 대화 수·본인 새 쪽지 수 집계). */
  public PageResponse<MyTradePostResponse> getMyTradePosts(
      long authorId, String rawQ, String rawStatus, Integer rawPage, Integer rawSize) {
    List<FieldErrorItem> errors = new ArrayList<>();

    String keywordLike = parseKeywordLike(rawQ, errors);
    TradeStatus status = parseOptionalTradeStatus(rawStatus, errors);
    int page = validatePage(rawPage, errors);
    int size = validateSize(rawSize, errors);

    if (!errors.isEmpty()) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT, CommonErrorCode.INVALID_INPUT.defaultMessage(), errors);
    }

    long offset = (long) (page - 1) * size;
    List<MyTradePostRow> rows;
    try {
      rows = myTradeMapper.findMyTradePosts(authorId, keywordLike, status, size + 1, offset);
    } catch (DataAccessException ex) {
      throw new ApiException(
          CommonErrorCode.SERVICE_UNAVAILABLE, "내 판매·나눔 글 목록을 불러올 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }

    boolean hasNext = rows.size() > size;
    List<MyTradePostRow> pageRows = hasNext ? rows.subList(0, size) : rows;
    Map<Long, RegionResponse> regionCache = new HashMap<>();
    List<MyTradePostResponse> items =
        pageRows.stream().map(row -> toMyTradePostResponse(row, regionCache)).toList();

    return new PageResponse<>(items, page, size, hasNext);
  }

  /** TRADE-07: 내 거래 이력 조회 (예약행 기준, 본인이 작성자 또는 확정 상대인 이력만 최근 예약순). */
  public PageResponse<MyTradeResponse> getMyTradeHistories(
      long memberId, String rawPerspective, String rawStatus, Integer rawPage, Integer rawSize) {
    List<FieldErrorItem> errors = new ArrayList<>();

    TradePerspective perspective = parseRequiredPerspective(rawPerspective, errors);
    TradeReservationStatus status = parseOptionalReservationStatus(rawStatus, errors);
    int page = validatePage(rawPage, errors);
    int size = validateSize(rawSize, errors);

    if (!errors.isEmpty()) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT, CommonErrorCode.INVALID_INPUT.defaultMessage(), errors);
    }

    long offset = (long) (page - 1) * size;
    List<MyTradeHistoryRow> rows;
    try {
      rows = myTradeMapper.findMyTradeHistories(memberId, perspective, status, size + 1, offset);
    } catch (DataAccessException ex) {
      throw new ApiException(
          CommonErrorCode.SERVICE_UNAVAILABLE, "내 거래 이력을 불러올 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }

    boolean hasNext = rows.size() > size;
    List<MyTradeHistoryRow> pageRows = hasNext ? rows.subList(0, size) : rows;
    Map<Long, RegionResponse> regionCache = new HashMap<>();
    List<MyTradeResponse> items =
        pageRows.stream().map(row -> toMyTradeResponse(row, perspective, regionCache)).toList();

    return new PageResponse<>(items, page, size, hasNext);
  }

  private MyTradePostResponse toMyTradePostResponse(
      MyTradePostRow row, Map<Long, RegionResponse> regionCache) {
    RegionResponse region =
        regionCache.computeIfAbsent(row.regionId(), regionService::findRegionResponseById);
    FileSummaryResponse image =
        FileSummaryResponse.of(
            row.imageId(),
            row.imagePurpose(),
            row.imageMimeType(),
            row.imageByteSize(),
            row.imageCreatedAt());
    return new MyTradePostResponse(
        Long.toString(row.id()),
        row.title(),
        row.tradeType().name(),
        row.price(),
        row.status().name(),
        region,
        Long.toString(row.categoryId()),
        image,
        formatUtc(row.createdAt()),
        formatUtc(row.updatedAt()),
        row.conversationCount(),
        row.newMessageCount());
  }

  private MyTradeResponse toMyTradeResponse(
      MyTradeHistoryRow row, TradePerspective perspective, Map<Long, RegionResponse> regionCache) {
    boolean deleted = row.postDeletedAt() != null;
    RegionResponse region =
        deleted
            ? null
            : regionCache.computeIfAbsent(
                row.postRegionId(), regionService::findRegionResponseById);
    FileSummaryResponse image =
        deleted
            ? null
            : FileSummaryResponse.of(
                row.imageId(),
                row.imagePurpose(),
                row.imageMimeType(),
                row.imageByteSize(),
                row.imageCreatedAt());

    MyTradePostSummaryResponse post =
        new MyTradePostSummaryResponse(
            Long.toString(row.postId()),
            row.postTitle(),
            row.postTradeType().name(),
            row.postPrice(),
            row.postStatus().name(),
            deleted,
            region,
            Long.toString(row.postCategoryId()),
            image,
            formatUtc(row.postCreatedAt()),
            formatUtc(row.postUpdatedAt()));

    TradeReservationResponse reservation =
        new TradeReservationResponse(
            Long.toString(row.reservationId()),
            Long.toString(row.postId()),
            new TradeMemberResponse(
                Long.toString(row.reservedMemberId()), row.reservedMemberNickname()),
            row.reservationStatus().name(),
            formatUtc(row.reservationCreatedAt()),
            formatUtc(row.reservationEndedAt()));

    return new MyTradeResponse(post, reservation, perspective.name());
  }

  private String formatUtc(LocalDateTime dateTime) {
    if (dateTime == null) {
      return null;
    }
    return ServerTime.format(dateTime.toInstant(ZoneOffset.UTC));
  }

  private String parseKeywordLike(String rawQ, List<FieldErrorItem> errors) {
    if (rawQ == null) {
      return null;
    }
    String trimmed = rawQ.trim();
    if (trimmed.isEmpty()) {
      return null;
    }
    if (trimmed.codePointCount(0, trimmed.length()) > MAX_QUERY_LENGTH) {
      errors.add(new FieldErrorItem("q", "INVALID_LENGTH", "검색어는 1자 이상 100자 이하로 입력해 주세요."));
      return null;
    }
    String escaped = trimmed.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    return "%" + escaped + "%";
  }

  private TradeStatus parseOptionalTradeStatus(String rawStatus, List<FieldErrorItem> errors) {
    if (rawStatus == null || rawStatus.isBlank()) {
      return null;
    }
    TradeStatus parsed = TradeStatus.parse(rawStatus).orElse(null);
    if (parsed == null) {
      errors.add(
          new FieldErrorItem(
              "status", "INVALID_VALUE", "status는 AVAILABLE, RESERVED, COMPLETED 중 하나여야 합니다."));
    }
    return parsed;
  }

  private TradePerspective parseRequiredPerspective(
      String rawPerspective, List<FieldErrorItem> errors) {
    if (rawPerspective == null || rawPerspective.isBlank()) {
      errors.add(new FieldErrorItem("perspective", "REQUIRED", "perspective는 필수입니다."));
      return null;
    }
    TradePerspective parsed = TradePerspective.parse(rawPerspective).orElse(null);
    if (parsed == null) {
      errors.add(
          new FieldErrorItem(
              "perspective", "INVALID_VALUE", "perspective는 AUTHOR 또는 PARTNER여야 합니다."));
    }
    return parsed;
  }

  private TradeReservationStatus parseOptionalReservationStatus(
      String rawStatus, List<FieldErrorItem> errors) {
    if (rawStatus == null || rawStatus.isBlank()) {
      return null;
    }
    TradeReservationStatus parsed = TradeReservationStatus.parse(rawStatus).orElse(null);
    if (parsed == null) {
      errors.add(
          new FieldErrorItem(
              "status", "INVALID_VALUE", "status는 RESERVED, CANCELLED, COMPLETED 중 하나여야 합니다."));
    }
    return parsed;
  }

  private int validatePage(Integer rawPage, List<FieldErrorItem> errors) {
    if (rawPage == null) {
      return DEFAULT_PAGE;
    }
    if (rawPage < 1) {
      errors.add(new FieldErrorItem("page", "OUT_OF_RANGE", "page는 1 이상이어야 합니다."));
      return DEFAULT_PAGE;
    }
    return rawPage;
  }

  private int validateSize(Integer rawSize, List<FieldErrorItem> errors) {
    if (rawSize == null) {
      return DEFAULT_SIZE;
    }
    if (rawSize < 1 || rawSize > MAX_SIZE) {
      errors.add(new FieldErrorItem("size", "OUT_OF_RANGE", "size는 1 이상 100 이하여야 합니다."));
      return DEFAULT_SIZE;
    }
    return rawSize;
  }
}
