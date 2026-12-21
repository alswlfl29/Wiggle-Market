package com.ssafy.market.home.service;

import com.ssafy.market.auth.mapper.AuthMemberMapper;
import com.ssafy.market.auth.security.InvalidMemberTokenException;
import com.ssafy.market.auth.security.MemberJwtService;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.auth.security.MemberRoleMapper;
import com.ssafy.market.common.dto.FileSummaryResponse;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.common.masking.PiiViewMapper;
import com.ssafy.market.common.masking.PublicSellerProfileView;
import com.ssafy.market.common.web.ServerTime;
import com.ssafy.market.home.dto.response.HomeResponse;
import com.ssafy.market.meta.dto.response.RegionResponse;
import com.ssafy.market.meta.service.CategoryService;
import com.ssafy.market.meta.service.RegionService;
import com.ssafy.market.sale.domain.HomeSaleQuery;
import com.ssafy.market.sale.domain.SaleDisplayStatus;
import com.ssafy.market.sale.domain.SaleSummaryRow;
import com.ssafy.market.sale.dto.response.SaleSummaryResponse;
import com.ssafy.market.sale.mapper.PublicSaleMapper;
import com.ssafy.market.trade.domain.TradeListQuery;
import com.ssafy.market.trade.domain.TradeSort;
import com.ssafy.market.trade.domain.TradeSummaryRow;
import com.ssafy.market.trade.dto.response.TradeSummaryResponse;
import com.ssafy.market.trade.mapper.PublicTradeMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("!bootstrap")
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class PublicHomeQueryService {

  public static final int MAX_SECTION_ITEMS = 5;
  private static final ZoneId SEOUL_ZONE = ZoneId.of("Asia/Seoul");
  private static final Pattern POSITIVE_ID_PATTERN = Pattern.compile("^[1-9][0-9]*$");

  private final PublicSaleMapper publicSaleMapper;
  private final PublicTradeMapper publicTradeMapper;
  private final CategoryService categoryService;
  private final RegionService regionService;
  private final PiiViewMapper piiViewMapper;
  private final MemberJwtService memberJwtService;
  private final MemberRoleMapper memberRoleMapper;
  private final AuthMemberMapper authMemberMapper;
  private final Clock clock;

  public HomeResponse getHome(String rawRegionId, String rawCategoryId, String authCookieToken) {
    List<FieldErrorItem> errors = new ArrayList<>();
    Long requestedRegionId = parseOptionalPositiveId(rawRegionId, "region_id", errors);
    Long requestedCategoryId = parseOptionalPositiveId(rawCategoryId, "category_id", errors);
    if (!errors.isEmpty()) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT, CommonErrorCode.INVALID_INPUT.defaultMessage(), errors);
    }

    List<Long> categoryIds = null;
    if (requestedCategoryId != null) {
      categoryIds = categoryService.findCategoryIdsIncludingChildren(requestedCategoryId);
      if (categoryIds.isEmpty()) {
        return new HomeResponse(List.of(), List.of(), List.of());
      }
    }

    Instant now = clock.instant();
    LocalDate seoulToday = now.atZone(SEOUL_ZONE).toLocalDate();
    LocalDateTime todayStartUtc =
        LocalDateTime.ofInstant(seoulToday.atStartOfDay(SEOUL_ZONE).toInstant(), ZoneOffset.UTC);
    LocalDateTime tomorrowStartUtc =
        LocalDateTime.ofInstant(
            seoulToday.plusDays(1).atStartOfDay(SEOUL_ZONE).toInstant(), ZoneOffset.UTC);
    LocalDateTime nowUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);

    List<SaleSummaryResponse> todaySales =
        loadHomeSales(
            new HomeSaleQuery(
                categoryIds, todayStartUtc, tomorrowStartUtc, nowUtc, MAX_SECTION_ITEMS),
            now);
    List<SaleSummaryResponse> upcomingSales =
        loadHomeSales(
            new HomeSaleQuery(categoryIds, tomorrowStartUtc, null, nowUtc, MAX_SECTION_ITEMS), now);
    List<TradeSummaryResponse> nearbyTrades =
        loadNearbyTrades(requestedRegionId, categoryIds, authCookieToken);

    return new HomeResponse(todaySales, upcomingSales, nearbyTrades);
  }

  private List<SaleSummaryResponse> loadHomeSales(HomeSaleQuery query, Instant now) {
    List<SaleSummaryRow> rows = publicSaleMapper.findHomeSales(query);
    return rows.stream().limit(MAX_SECTION_ITEMS).map(row -> toSaleSummary(row, now)).toList();
  }

  private List<TradeSummaryResponse> loadNearbyTrades(
      Long requestedRegionId, List<Long> categoryIds, String authCookieToken) {
    List<Long> regionIds = null;
    if (requestedRegionId != null) {
      regionIds = regionService.findDescendantRegionIdsOrEmpty(requestedRegionId);
      if (regionIds.isEmpty()) {
        return List.of();
      }
    } else {
      Optional<String> memberRegionName = resolveAuthenticatedMemberRegion(authCookieToken);
      if (memberRegionName.isPresent()) {
        List<Long> matched =
            regionService.findDescendantRegionIdsByMemberRegionName(memberRegionName.get());
        if (!matched.isEmpty()) {
          regionIds = matched;
        }
      }
    }

    TradeListQuery tradeQuery =
        new TradeListQuery(
            null,
            null,
            categoryIds,
            regionIds,
            null,
            null,
            false,
            TradeSort.LATEST,
            MAX_SECTION_ITEMS,
            0);
    List<TradeSummaryRow> rows = publicTradeMapper.findPublicTradePosts(tradeQuery);
    Map<Long, RegionResponse> regionCache = new HashMap<>();
    return rows.stream()
        .limit(MAX_SECTION_ITEMS)
        .map(row -> toTradeSummary(row, regionCache))
        .toList();
  }

  private Optional<String> resolveAuthenticatedMemberRegion(String authCookieToken) {
    if (authCookieToken == null || authCookieToken.isBlank()) {
      return Optional.empty();
    }
    long memberId;
    try {
      memberId = memberJwtService.verify(authCookieToken);
    } catch (InvalidMemberTokenException ex) {
      return Optional.empty();
    }
    boolean isMember =
        memberRoleMapper
            .findCurrentRole(memberId)
            .map(role -> MemberRole.MEMBER.name().equals(role))
            .orElse(false);
    if (!isMember) {
      return Optional.empty();
    }
    return authMemberMapper
        .findRegionById(memberId)
        .map(String::trim)
        .filter(value -> !value.isEmpty());
  }

  private SaleSummaryResponse toSaleSummary(SaleSummaryRow row, Instant now) {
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

  private TradeSummaryResponse toTradeSummary(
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
}
