package com.ssafy.market.trade.service;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.file.domain.FilePurpose;
import com.ssafy.market.file.domain.StoredFileRecord;
import com.ssafy.market.file.mapper.FileMapper;
import com.ssafy.market.meta.domain.Category;
import com.ssafy.market.meta.domain.Region;
import com.ssafy.market.meta.error.MetaErrorCode;
import com.ssafy.market.meta.mapper.CategoryMapper;
import com.ssafy.market.meta.mapper.RegionMapper;
import com.ssafy.market.trade.domain.NewTradePostCommand;
import com.ssafy.market.trade.domain.TradePostImageLink;
import com.ssafy.market.trade.domain.TradePostLockRow;
import com.ssafy.market.trade.domain.TradeStatus;
import com.ssafy.market.trade.domain.TradeType;
import com.ssafy.market.trade.domain.UpdateTradePostCommand;
import com.ssafy.market.trade.dto.request.TradePostCreateRequest;
import com.ssafy.market.trade.dto.request.TradePostUpdateRequest;
import com.ssafy.market.trade.dto.response.TradeDetailResponse;
import com.ssafy.market.trade.error.TradeErrorCode;
import com.ssafy.market.trade.mapper.TradePostMapper;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
public class TradePostService {

  private static final int MAX_TITLE_LENGTH = 100;
  private static final int MAX_BODY_LENGTH = 750;
  private static final int MAX_IMAGE_COUNT = 10;
  private static final long MAX_SAFE_TRADE_PRICE = 9_007_199_254_740_991L;
  private static final Pattern POSITIVE_ID_PATTERN = Pattern.compile("^[1-9][0-9]*$");

  private final TradePostMapper tradePostMapper;
  private final TradeDetailService tradeDetailService;
  private final CategoryMapper categoryMapper;
  private final RegionMapper regionMapper;
  private final FileMapper fileMapper;
  private final Clock clock;

  /** TRADE-03: 개인 거래 글 등록. */
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public TradeDetailResponse create(AuthenticatedMember member, TradePostCreateRequest request) {
    if (request == null) {
      throw new ApiException(CommonErrorCode.INVALID_INPUT, "거래 글 입력값을 확인해 주세요.");
    }

    List<FieldErrorItem> errors = new ArrayList<>();

    TradeType tradeType = validateTradeType(request.getTradeType(), errors);
    String title = validateRequiredText(request.getTitle(), "title", MAX_TITLE_LENGTH, errors);
    String body = validateRequiredText(request.getBody(), "body", MAX_BODY_LENGTH, errors);
    Long categoryId = validatePositiveIdNode(request.getCategoryId(), "category_id", errors);
    Long regionId = validatePositiveIdNode(request.getRegionId(), "region_id", errors);
    Long price = validatePriceNode(request.getPrice(), errors);
    String meetingPlace = normalizeNullableText(request.getMeetingPlace());
    List<Long> imageIds =
        request.isImageIdsPresent()
            ? validateImageIdsNode(request.getImageIds(), errors)
            : List.of();

    if (tradeType == TradeType.GIVEAWAY && price != null && price != 0L) {
      errors.add(new FieldErrorItem("price", "INVALID_VALUE", "나눔 거래의 가격은 0원이어야 합니다."));
    }

    if (!errors.isEmpty()) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT, "거래 글 입력값을 확인해 주세요.", List.copyOf(errors));
    }

    validateCategoryPolicy(categoryId);
    validateSelectableRegion(regionId);
    validateOwnedTradeImages(member.id(), imageIds);

    NewTradePostCommand command =
        new NewTradePostCommand(
            member.id(), categoryId, regionId, tradeType, title, body, price, meetingPlace);
    int inserted = tradePostMapper.insertTradePost(command);
    if (inserted != 1 || command.getId() == null) {
      throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
    }

    long postId = command.getId();
    if (!imageIds.isEmpty()) {
      tradePostMapper.insertTradePostImages(toImageLinks(postId, imageIds));
    }

    return tradeDetailService.getTradeDetail(Long.toString(postId), member);
  }

  /** TRADE-04: 개인 거래 글 수정. 글 잠금 아래 본인·미삭제·AVAILABLE 및 변경 후 전체 입력을 재검증한다. */
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public TradeDetailResponse update(
      AuthenticatedMember member, String rawPostId, TradePostUpdateRequest request) {
    long postId = parsePositivePostId(rawPostId);
    if (request == null || !request.hasAnyField()) {
      throw new ApiException(CommonErrorCode.INVALID_INPUT, "변경할 필드를 하나 이상 입력해 주세요.");
    }

    TradePostLockRow locked =
        tradePostMapper
            .lockTradePostById(postId)
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));

    if (locked.authorId() != member.id() || locked.deletedAt() != null) {
      throw new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND);
    }
    if (locked.status() != TradeStatus.AVAILABLE) {
      throw new ApiException(TradeErrorCode.TRADE_NOT_EDITABLE);
    }

    List<FieldErrorItem> errors = new ArrayList<>();

    TradeType tradeType =
        request.isTradeTypePresent()
            ? validateTradeType(request.getTradeType(), errors)
            : locked.tradeType();
    String title =
        request.isTitlePresent()
            ? validateRequiredText(request.getTitle(), "title", MAX_TITLE_LENGTH, errors)
            : locked.title();
    String body =
        request.isBodyPresent()
            ? validateRequiredText(request.getBody(), "body", MAX_BODY_LENGTH, errors)
            : locked.body();
    Long categoryId =
        request.isCategoryIdPresent()
            ? validatePositiveIdNode(request.getCategoryId(), "category_id", errors)
            : Long.valueOf(locked.categoryId());
    Long regionId =
        request.isRegionIdPresent()
            ? validatePositiveIdNode(request.getRegionId(), "region_id", errors)
            : Long.valueOf(locked.regionId());
    Long price =
        request.isPricePresent()
            ? validatePriceNode(request.getPrice(), errors)
            : Long.valueOf(locked.price());
    String meetingPlace =
        request.isMeetingPlacePresent()
            ? normalizeNullableText(request.getMeetingPlace())
            : locked.meetingPlace();
    List<Long> newImageIds =
        request.isImageIdsPresent() ? validateImageIdsNode(request.getImageIds(), errors) : null;

    if (tradeType == TradeType.GIVEAWAY && price != null && price != 0L) {
      errors.add(new FieldErrorItem("price", "INVALID_VALUE", "나눔 거래의 가격은 0원이어야 합니다."));
    }

    if (!errors.isEmpty()) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT, "거래 글 입력값을 확인해 주세요.", List.copyOf(errors));
    }

    if (request.isCategoryIdPresent()) {
      validateCategoryPolicy(categoryId);
    }
    if (request.isRegionIdPresent()) {
      validateSelectableRegion(regionId);
    }
    if (request.isImageIdsPresent()) {
      validateOwnedTradeImages(member.id(), newImageIds);
    }

    LocalDateTime utcNow = utcNow();
    int updated =
        tradePostMapper.updateTradePost(
            new UpdateTradePostCommand(
                postId, categoryId, regionId, tradeType, title, body, price, meetingPlace, utcNow));
    if (updated != 1) {
      throw new ApiException(TradeErrorCode.TRADE_NOT_EDITABLE);
    }

    if (request.isImageIdsPresent()) {
      tradePostMapper.deleteTradePostImages(postId);
      if (!newImageIds.isEmpty()) {
        tradePostMapper.insertTradePostImages(toImageLinks(postId, newImageIds));
      }
    }

    return tradeDetailService.getTradeDetail(Long.toString(postId), member);
  }

  /** TRADE-05: 개인 거래 글 논리 삭제. 이미 본인 삭제 완료이면 멱등하게 204를 반환하고 참조 데이터를 보존한다. */
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public void delete(AuthenticatedMember member, String rawPostId) {
    long postId = parsePositivePostId(rawPostId);

    TradePostLockRow locked =
        tradePostMapper
            .lockTradePostById(postId)
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));

    if (locked.authorId() != member.id()) {
      throw new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND);
    }
    if (locked.deletedAt() != null) {
      return;
    }
    if (locked.status() != TradeStatus.AVAILABLE) {
      throw new ApiException(TradeErrorCode.TRADE_NOT_EDITABLE);
    }

    int updated = tradePostMapper.softDeleteTradePost(postId, utcNow());
    if (updated != 1) {
      throw new ApiException(TradeErrorCode.TRADE_NOT_EDITABLE);
    }
  }

  private void validateCategoryPolicy(long categoryId) {
    Category category = categoryMapper.findById(categoryId).orElse(null);
    if (category == null || category.parentId() == null) {
      throw new ApiException(MetaErrorCode.CATEGORY_POLICY_INVALID, "대분류가 아닌 유효한 하위 품목을 선택해 주세요.");
    }
  }

  private void validateSelectableRegion(long regionId) {
    Region region = regionMapper.findById(regionId).orElse(null);
    if (region == null) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          "거래 지역을 확인해 주세요.",
          List.of(new FieldErrorItem("region_id", "INVALID_VALUE", "존재하지 않는 지역입니다.")));
    }
    if (region.level() == null || !region.level().isSelectableActivityLevel()) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          "거래 지역을 확인해 주세요.",
          List.of(
              new FieldErrorItem("region_id", "INVALID_VALUE", "시군구 또는 동 단위의 거래 지역을 선택해 주세요.")));
    }
  }

  private void validateOwnedTradeImages(long memberId, List<Long> fileIds) {
    if (fileIds.isEmpty()) {
      return;
    }
    List<StoredFileRecord> found = fileMapper.findByIds(fileIds);
    Map<Long, StoredFileRecord> byId = new HashMap<>(found.size());
    for (StoredFileRecord record : found) {
      byId.put(record.id(), record);
    }
    for (Long fileId : fileIds) {
      StoredFileRecord record = byId.get(fileId);
      if (record == null
          || record.ownerId() != memberId
          || !FilePurpose.TRADE_IMAGE.name().equals(record.purpose())) {
        throw new ApiException(
            CommonErrorCode.FILE_ACCESS_DENIED, "본인이 업로드한 개인 거래 이미지(TRADE_IMAGE)만 연결할 수 있습니다.");
      }
    }
  }

  private TradeType validateTradeType(String rawTradeType, List<FieldErrorItem> errors) {
    if (rawTradeType == null || rawTradeType.trim().isEmpty()) {
      errors.add(new FieldErrorItem("trade_type", "REQUIRED", "거래 유형을 선택해 주세요."));
      return null;
    }
    String trimmed = rawTradeType.trim();
    if ("GIVEAWAY".equals(trimmed)) {
      return TradeType.GIVEAWAY;
    }
    if ("USED".equals(trimmed)) {
      return TradeType.USED;
    }
    errors.add(
        new FieldErrorItem("trade_type", "INVALID_VALUE", "거래 유형은 GIVEAWAY 또는 USED만 허용됩니다."));
    return null;
  }

  private String validateRequiredText(
      String rawValue, String fieldName, int maxLength, List<FieldErrorItem> errors) {
    if (rawValue == null || rawValue.trim().isEmpty()) {
      errors.add(new FieldErrorItem(fieldName, "REQUIRED", fieldName + " 항목은 필수입니다."));
      return null;
    }
    String trimmed = rawValue.trim();
    if (trimmed.codePointCount(0, trimmed.length()) > maxLength) {
      errors.add(
          new FieldErrorItem(
              fieldName, "INVALID_LENGTH", fieldName + " 항목은 1~" + maxLength + "자로 입력해 주세요."));
      return null;
    }
    return trimmed;
  }

  private String normalizeNullableText(String rawValue) {
    if (rawValue == null) {
      return null;
    }
    String trimmed = rawValue.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  private Long validatePositiveIdNode(
      JsonNode node, String fieldName, List<FieldErrorItem> errors) {
    if (node == null || node.isNull()) {
      errors.add(new FieldErrorItem(fieldName, "REQUIRED", fieldName + " 항목은 필수입니다."));
      return null;
    }
    if (!node.isString()) {
      errors.add(new FieldErrorItem(fieldName, "INVALID_FORMAT", "양의 정수 문자열 ID를 입력해 주세요."));
      return null;
    }
    String trimmed = node.stringValue().trim();
    if (trimmed.isEmpty()) {
      errors.add(new FieldErrorItem(fieldName, "REQUIRED", fieldName + " 항목은 필수입니다."));
      return null;
    }
    if (!POSITIVE_ID_PATTERN.matcher(trimmed).matches()) {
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

  private Long validatePriceNode(JsonNode node, List<FieldErrorItem> errors) {
    if (node == null || node.isNull()) {
      errors.add(new FieldErrorItem("price", "REQUIRED", "가격을 입력해 주세요."));
      return null;
    }
    if (!node.isIntegralNumber()) {
      errors.add(new FieldErrorItem("price", "INVALID_FORMAT", "가격은 0 이상의 정수 숫자여야 합니다."));
      return null;
    }
    if (!node.canConvertToLong()) {
      errors.add(new FieldErrorItem("price", "OUT_OF_RANGE", "허용 범위를 벗어난 가격입니다."));
      return null;
    }
    long value = node.longValue();
    if (value < 0L || value > MAX_SAFE_TRADE_PRICE) {
      errors.add(new FieldErrorItem("price", "OUT_OF_RANGE", "가격은 0 이상 안전한 정수 범위여야 합니다."));
      return null;
    }
    return value;
  }

  private List<Long> validateImageIdsNode(JsonNode node, List<FieldErrorItem> errors) {
    if (node == null || node.isNull()) {
      errors.add(new FieldErrorItem("image_ids", "INVALID_FORMAT", "image_ids는 문자열 배열이어야 합니다."));
      return List.of();
    }
    if (!node.isArray()) {
      errors.add(new FieldErrorItem("image_ids", "INVALID_FORMAT", "image_ids는 문자열 배열이어야 합니다."));
      return List.of();
    }
    if (node.size() > MAX_IMAGE_COUNT) {
      errors.add(
          new FieldErrorItem(
              "image_ids", "MAX_EXCEEDED", "사진은 최대 " + MAX_IMAGE_COUNT + "장까지 첨부할 수 있습니다."));
      return List.of();
    }

    List<Long> parsed = new ArrayList<>(node.size());
    Set<Long> seen = new HashSet<>(node.size());
    boolean duplicated = false;
    for (int i = 0; i < node.size(); i++) {
      JsonNode element = node.get(i);
      Long id = validatePositiveIdNode(element, "image_ids[" + i + "]", errors);
      if (id != null) {
        if (!seen.add(id)) {
          duplicated = true;
        }
        parsed.add(id);
      }
    }
    if (duplicated) {
      errors.add(new FieldErrorItem("image_ids", "DUPLICATE_VALUE", "중복된 이미지를 연결할 수 없습니다."));
    }
    return List.copyOf(parsed);
  }

  private List<TradePostImageLink> toImageLinks(long postId, List<Long> imageIds) {
    List<TradePostImageLink> links = new ArrayList<>(imageIds.size());
    for (int i = 0; i < imageIds.size(); i++) {
      links.add(new TradePostImageLink(postId, imageIds.get(i), i));
    }
    return links;
  }

  private long parsePositivePostId(String rawPostId) {
    if (rawPostId == null || rawPostId.isBlank()) {
      throw invalidPostId("post_id를 입력해 주세요.");
    }
    String trimmed = rawPostId.trim();
    if (!POSITIVE_ID_PATTERN.matcher(trimmed).matches()) {
      throw invalidPostId("양의 정수 ID를 입력해 주세요.");
    }
    try {
      return Long.parseLong(trimmed);
    } catch (NumberFormatException ex) {
      throw invalidPostId("허용 범위를 벗어난 ID입니다.");
    }
  }

  private ApiException invalidPostId(String message) {
    return new ApiException(
        CommonErrorCode.INVALID_INPUT,
        CommonErrorCode.INVALID_INPUT.defaultMessage(),
        List.of(new FieldErrorItem("post_id", "INVALID_FORMAT", message)));
  }

  private LocalDateTime utcNow() {
    return LocalDateTime.ofInstant(clock.instant().truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
  }
}
