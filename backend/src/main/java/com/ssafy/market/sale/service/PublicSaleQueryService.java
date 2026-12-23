package com.ssafy.market.sale.service;

import com.ssafy.market.common.dto.FileSummaryResponse;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.common.masking.PiiViewMapper;
import com.ssafy.market.common.masking.PublicSellerProfileView;
import com.ssafy.market.common.response.PageResponse;
import com.ssafy.market.common.web.ServerTime;
import com.ssafy.market.meta.service.CategoryService;
import com.ssafy.market.sale.domain.SaleDisplayStatus;
import com.ssafy.market.sale.domain.SaleListQuery;
import com.ssafy.market.sale.domain.SaleSort;
import com.ssafy.market.sale.domain.SaleSummaryRow;
import com.ssafy.market.sale.dto.response.SaleSummaryResponse;
import com.ssafy.market.sale.mapper.PublicSaleMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("!bootstrap")
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class PublicSaleQueryService {

  private static final Pattern POSITIVE_ID_PATTERN = Pattern.compile("^[1-9][0-9]*$");
  private static final int MAX_QUERY_LENGTH = 100;
  private static final long MAX_SALE_PRICE = 10_000_000L;
  private static final int DEFAULT_PAGE = 1;
  private static final int DEFAULT_SIZE = 20;
  private static final int MAX_SIZE = 100;

  private final PublicSaleMapper publicSaleMapper;
  private final CategoryService categoryService;
  private final PiiViewMapper piiViewMapper;
  private final Clock clock;

  public PageResponse<SaleSummaryResponse> searchSales(
      String rawQ,
      String rawCategoryId,
      String rawDisplayStatus,
      Long minPrice,
      Long maxPrice,
      String rawSort,
      Integer rawPage,
      Integer rawSize) {
    List<FieldErrorItem> errors = new ArrayList<>();

    String keywordLike = parseKeywordLike(rawQ, errors);
    Long categoryId = parseOptionalPositiveId(rawCategoryId, "category_id", errors);
    SaleDisplayStatus displayStatus = parseOptionalDisplayStatus(rawDisplayStatus, errors);
    validatePriceRange(minPrice, maxPrice, errors);
    SaleSort sort = parseSort(rawSort, errors);
    int page = validatePage(rawPage, errors);
    int size = validateSize(rawSize, errors);

    if (!errors.isEmpty()) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT, CommonErrorCode.INVALID_INPUT.defaultMessage(), errors);
    }

    if (displayStatus == SaleDisplayStatus.RESTRICTED) {
      return new PageResponse<>(List.of(), page, size, false);
    }

    List<Long> categoryIds = null;
    if (categoryId != null) {
      categoryIds = categoryService.findCategoryIdsIncludingChildren(categoryId);
      if (categoryIds.isEmpty()) {
        return new PageResponse<>(List.of(), page, size, false);
      }
    }

    Instant now = clock.instant();
    LocalDateTime nowUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
    long offset = (long) (page - 1) * size;
    SaleListQuery query =
        new SaleListQuery(
            keywordLike,
            categoryIds,
            displayStatus,
            minPrice,
            maxPrice,
            sort,
            nowUtc,
            size + 1,
            offset);

    List<SaleSummaryRow> rows = publicSaleMapper.findPublicSales(query);
    boolean hasNext = rows.size() > size;
    List<SaleSummaryRow> pageRows = hasNext ? rows.subList(0, size) : rows;

    List<SaleSummaryResponse> items = pageRows.stream().map(row -> toResponse(row, now)).toList();
    return new PageResponse<>(items, page, size, hasNext);
  }

  private SaleSummaryResponse toResponse(SaleSummaryRow row, Instant now) {
    Instant startsAt = row.startsAt().toInstant(ZoneOffset.UTC);
    Instant endsAt = row.endsAt().toInstant(ZoneOffset.UTC);
    int remainingQuantity = row.remainingQuantity();
    SaleDisplayStatus status =
        SaleDisplayStatus.resolve(row.restricted(), startsAt, endsAt, remainingQuantity, now);
    PublicSellerProfileView seller =
        piiViewMapper.toPublicSellerProfile(
            Long.toString(row.sellerId()),
            row.sellerDisplayName(),
            row.sellerIntroduction(),
            row.sellerCustomerPhone(),
            row.sellerStoreUrl());
    FileSummaryResponse image =
        FileSummaryResponse.of(
            row.imageId(),
            row.imagePurpose(),
            row.imageMimeType(),
            row.imageByteSize(),
            row.imageCreatedAt());
    return new SaleSummaryResponse(
        Long.toString(row.id()),
        Long.toString(row.productId()),
        row.title(),
        Long.toString(row.categoryId()),
        seller,
        image,
        row.unitPrice(),
        row.deliveryFee(),
        ServerTime.format(startsAt),
        ServerTime.format(endsAt),
        status.name(),
        remainingQuantity);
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

  private SaleDisplayStatus parseOptionalDisplayStatus(
      String rawDisplayStatus, List<FieldErrorItem> errors) {
    if (rawDisplayStatus == null || rawDisplayStatus.isBlank()) {
      return null;
    }
    SaleDisplayStatus parsed = SaleDisplayStatus.parse(rawDisplayStatus).orElse(null);
    if (parsed == null) {
      errors.add(
          new FieldErrorItem(
              "display_status",
              "INVALID_VALUE",
              "display_status는 SCHEDULED, ON_SALE, SOLD_OUT, ENDED, RESTRICTED 중 하나여야 합니다."));
    }
    return parsed;
  }

  private void validatePriceRange(Long minPrice, Long maxPrice, List<FieldErrorItem> errors) {
    if (minPrice != null && (minPrice < 0 || minPrice > MAX_SALE_PRICE)) {
      errors.add(new FieldErrorItem("min_price", "OUT_OF_RANGE", "최소 가격은 0원 이상 1,000만원 이하여야 합니다."));
    }
    if (maxPrice != null && (maxPrice < 0 || maxPrice > MAX_SALE_PRICE)) {
      errors.add(new FieldErrorItem("max_price", "OUT_OF_RANGE", "최대 가격은 0원 이상 1,000만원 이하여야 합니다."));
    }
    if (minPrice != null && maxPrice != null && minPrice > maxPrice) {
      errors.add(new FieldErrorItem("min_price", "INVALID_RANGE", "최소 가격은 최대 가격보다 클 수 없습니다."));
    }
  }

  private SaleSort parseSort(String rawSort, List<FieldErrorItem> errors) {
    SaleSort parsed = SaleSort.parse(rawSort).orElse(null);
    if (parsed == null) {
      errors.add(
          new FieldErrorItem(
              "sort", "INVALID_VALUE", "정렬은 DEFAULT, STARTS_ASC 또는 STARTS_DESC만 허용됩니다."));
      return SaleSort.STARTS_ASC;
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
