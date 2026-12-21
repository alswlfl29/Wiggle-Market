package com.ssafy.market.trade.service;

import com.ssafy.market.common.dto.FileSummaryResponse;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.common.response.PageResponse;
import com.ssafy.market.common.web.ServerTime;
import com.ssafy.market.meta.dto.response.RegionResponse;
import com.ssafy.market.meta.service.CategoryService;
import com.ssafy.market.meta.service.RegionService;
import com.ssafy.market.trade.domain.TradeListQuery;
import com.ssafy.market.trade.domain.TradeSort;
import com.ssafy.market.trade.domain.TradeSummaryRow;
import com.ssafy.market.trade.domain.TradeType;
import com.ssafy.market.trade.dto.response.TradeSummaryResponse;
import com.ssafy.market.trade.mapper.PublicTradeMapper;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("!bootstrap")
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class PublicTradeQueryService {

  private static final Pattern POSITIVE_ID_PATTERN = Pattern.compile("^[1-9][0-9]*$");
  private static final int MAX_QUERY_LENGTH = 100;
  private static final long MAX_TRADE_PRICE = 9_007_199_254_740_991L;
  private static final int DEFAULT_PAGE = 1;
  private static final int DEFAULT_SIZE = 20;
  private static final int MAX_SIZE = 100;

  private final PublicTradeMapper publicTradeMapper;
  private final CategoryService categoryService;
  private final RegionService regionService;

  public PageResponse<TradeSummaryResponse> searchTradePosts(
      String rawQ,
      String rawTradeType,
      String rawCategoryId,
      String rawRegionId,
      Long minPrice,
      Long maxPrice,
      Boolean rawExcludeCompleted,
      String rawSort,
      Integer rawPage,
      Integer rawSize) {
    List<FieldErrorItem> errors = new ArrayList<>();

    String keywordLike = parseKeywordLike(rawQ, errors);
    TradeType tradeType = parseOptionalTradeType(rawTradeType, errors);
    Long categoryId = parseOptionalPositiveId(rawCategoryId, "category_id", errors);
    Long regionId = parseOptionalPositiveId(rawRegionId, "region_id", errors);
    validatePriceRange(minPrice, maxPrice, errors);
    boolean excludeCompleted = Boolean.TRUE.equals(rawExcludeCompleted);
    TradeSort sort = parseSort(rawSort, errors);
    int page = validatePage(rawPage, errors);
    int size = validateSize(rawSize, errors);

    if (!errors.isEmpty()) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT, CommonErrorCode.INVALID_INPUT.defaultMessage(), errors);
    }

    List<Long> categoryIds = null;
    if (categoryId != null) {
      categoryIds = categoryService.findCategoryIdsIncludingChildren(categoryId);
      if (categoryIds.isEmpty()) {
        return new PageResponse<>(List.of(), page, size, false);
      }
    }

    List<Long> regionIds = null;
    if (regionId != null) {
      regionIds = regionService.findDescendantRegionIdsOrEmpty(regionId);
      if (regionIds.isEmpty()) {
        return new PageResponse<>(List.of(), page, size, false);
      }
    }

    long offset = (long) (page - 1) * size;
    TradeListQuery query =
        new TradeListQuery(
            keywordLike,
            tradeType,
            categoryIds,
            regionIds,
            minPrice,
            maxPrice,
            excludeCompleted,
            sort,
            size + 1,
            offset);

    List<TradeSummaryRow> rows = publicTradeMapper.findPublicTradePosts(query);
    boolean hasNext = rows.size() > size;
    List<TradeSummaryRow> pageRows = hasNext ? rows.subList(0, size) : rows;

    Map<Long, RegionResponse> regionCache = new HashMap<>();
    List<TradeSummaryResponse> items =
        pageRows.stream().map(row -> toResponse(row, regionCache)).toList();
    return new PageResponse<>(items, page, size, hasNext);
  }

  private TradeSummaryResponse toResponse(
      TradeSummaryRow row, Map<Long, RegionResponse> regionCache) {
    RegionResponse region =
        regionCache.computeIfAbsent(row.regionId(), regionService::findRegionResponseById);
    FileSummaryResponse image =
        FileSummaryResponse.of(
            row.imageId(),
            row.imagePurpose(),
            row.imageMimeType(),
            row.imageByteSize(),
            row.imageCreatedAt());
    return new TradeSummaryResponse(
        Long.toString(row.id()),
        row.title(),
        row.tradeType().name(),
        row.price(),
        row.status().name(),
        region,
        Long.toString(row.categoryId()),
        image,
        ServerTime.format(row.createdAt().toInstant(ZoneOffset.UTC)),
        ServerTime.format(row.updatedAt().toInstant(ZoneOffset.UTC)));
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

  private TradeType parseOptionalTradeType(String rawTradeType, List<FieldErrorItem> errors) {
    if (rawTradeType == null || rawTradeType.isBlank()) {
      return null;
    }
    TradeType parsed = TradeType.parse(rawTradeType).orElse(null);
    if (parsed == null) {
      errors.add(
          new FieldErrorItem("trade_type", "INVALID_VALUE", "trade_type은 GIVEAWAY 또는 USED여야 합니다."));
    }
    return parsed;
  }

  private Long parseOptionalPositiveId(
      String rawId, String fieldName, List<FieldErrorItem> errors) {
    if (rawId == null || rawId.isBlank()) {
      return null;
    }
    String trimmed = rawId.trim();
    if (!POSITIVE_ID_PATTERN.matcher(trimmed).matches()) {
      errors.add(new FieldErrorItem(fieldName, "INVALID_FORMAT", "양의 정수 ID를 입력해 주세요."));
      return null;
    }
    try {
      return Long.parseLong(trimmed);
    } catch (NumberFormatException ex) {
      errors.add(new FieldErrorItem(fieldName, "INVALID_FORMAT", "허용 범위를 벗어난 ID입니다."));
      return null;
    }
  }

  private void validatePriceRange(Long minPrice, Long maxPrice, List<FieldErrorItem> errors) {
    if (minPrice != null && (minPrice < 0 || minPrice > MAX_TRADE_PRICE)) {
      errors.add(new FieldErrorItem("min_price", "OUT_OF_RANGE", "최소 가격이 허용 범위를 벗어났습니다."));
    }
    if (maxPrice != null && (maxPrice < 0 || maxPrice > MAX_TRADE_PRICE)) {
      errors.add(new FieldErrorItem("max_price", "OUT_OF_RANGE", "최대 가격이 허용 범위를 벗어났습니다."));
    }
    if (minPrice != null && maxPrice != null && minPrice > maxPrice) {
      errors.add(new FieldErrorItem("min_price", "INVALID_RANGE", "최소 가격은 최대 가격보다 클 수 없습니다."));
    }
  }

  private TradeSort parseSort(String rawSort, List<FieldErrorItem> errors) {
    TradeSort parsed = TradeSort.parse(rawSort).orElse(null);
    if (parsed == null) {
      errors.add(new FieldErrorItem("sort", "INVALID_VALUE", "정렬은 LATEST 또는 PRICE_ASC만 허용됩니다."));
      return TradeSort.LATEST;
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
