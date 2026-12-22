package com.ssafy.market.sale.service;

import com.ssafy.market.common.dto.FileSummaryResponse;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.common.masking.PiiViewMapper;
import com.ssafy.market.common.masking.PublicSellerProfileView;
import com.ssafy.market.common.masking.SellerMaskedRecipientView;
import com.ssafy.market.common.web.ServerTime;
import com.ssafy.market.order.domain.OrderPaymentOperationSummary;
import com.ssafy.market.order.domain.OrderStatus;
import com.ssafy.market.order.domain.OrderStatusCountRow;
import com.ssafy.market.order.dto.response.OrderPaymentOperationResponse;
import com.ssafy.market.order.dto.response.OrderStatusCountsResponse;
import com.ssafy.market.order.service.OrderProductSnapshotBuilder;
import com.ssafy.market.question.domain.QuestionRecord;
import com.ssafy.market.question.dto.response.QuestionCounts;
import com.ssafy.market.question.dto.response.QuestionResponse;
import com.ssafy.market.sale.domain.SaleDisplayStatus;
import com.ssafy.market.sale.domain.SaleOrderStatusCountRow;
import com.ssafy.market.sale.domain.SaleQuestionCountRow;
import com.ssafy.market.sale.domain.SaleSummaryRow;
import com.ssafy.market.sale.domain.SellerOrderDetailRow;
import com.ssafy.market.sale.domain.SellerOrderSummaryRow;
import com.ssafy.market.sale.domain.SellerQuestionFilter;
import com.ssafy.market.sale.domain.SellerSaleCountQuery;
import com.ssafy.market.sale.domain.SellerSaleListQuery;
import com.ssafy.market.sale.domain.SellerSaleOrderCountQuery;
import com.ssafy.market.sale.domain.SellerSaleOrderQuery;
import com.ssafy.market.sale.domain.SellerSaleQuestionCountQuery;
import com.ssafy.market.sale.domain.SellerSaleQuestionQuery;
import com.ssafy.market.sale.dto.response.SaleSummaryResponse;
import com.ssafy.market.sale.dto.response.SellerOrderDetailResponse;
import com.ssafy.market.sale.dto.response.SellerOrderSummaryResponse;
import com.ssafy.market.sale.dto.response.SellerSaleIndexResponse;
import com.ssafy.market.sale.dto.response.SellerSaleListResponse;
import com.ssafy.market.sale.dto.response.SellerSaleOrderListResponse;
import com.ssafy.market.sale.dto.response.SellerSaleQuestionListResponse;
import com.ssafy.market.sale.dto.response.SellerSaleStatusCountsResponse;
import com.ssafy.market.sale.mapper.SellerSaleMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

@Service
@Profile("!bootstrap")
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class SellerSaleQueryService {

  private static final Pattern POSITIVE_ID_PATTERN = Pattern.compile("^[1-9][0-9]*$");
  private static final int MAX_QUERY_LENGTH = 100;
  private static final int DEFAULT_PAGE = 1;
  private static final int DEFAULT_SIZE = 20;
  private static final int MAX_SIZE = 100;
  private static final OrderStatusCountsResponse ZERO_ORDER_COUNTS =
      new OrderStatusCountsResponse(0L, 0L, 0L, 0L, 0L, 0L);
  private static final QuestionCounts ZERO_QUESTION_COUNTS = new QuestionCounts(0L, 0L, 0L);

  private final SellerSaleMapper sellerSaleMapper;
  private final OrderProductSnapshotBuilder snapshotBuilder;
  private final PiiViewMapper piiViewMapper;
  private final Clock clock;

  public SellerSaleListResponse searchMySales(
      long sellerId,
      String rawQ,
      String rawDisplayStatus,
      String rawQuestionFilter,
      String rawFrom,
      String rawTo,
      Integer rawPage,
      Integer rawSize) {
    List<FieldErrorItem> errors = new ArrayList<>();

    String keywordLike = parseKeywordLike(rawQ, errors);
    SaleDisplayStatus displayStatus = parseOptionalDisplayStatus(rawDisplayStatus, errors);
    SellerQuestionFilter questionFilter = parseQuestionFilter(rawQuestionFilter, errors);
    LocalDateTime fromUtc = parseOptionalOffsetDateTime(rawFrom, "from", errors);
    LocalDateTime toUtc = parseOptionalOffsetDateTime(rawTo, "to", errors);
    validateTimeRange(fromUtc, toUtc, errors);
    int page = validatePage(rawPage, errors);
    int size = validateSize(rawSize, errors);

    throwIfInvalid(errors);

    Instant now = clock.instant();
    LocalDateTime nowUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
    long offset = (long) (page - 1) * size;

    SellerSaleListQuery listQuery =
        new SellerSaleListQuery(
            sellerId,
            keywordLike,
            displayStatus,
            questionFilter,
            fromUtc,
            toUtc,
            nowUtc,
            size + 1,
            offset);
    List<SaleSummaryRow> rows = sellerSaleMapper.findSellerSales(listQuery);
    boolean hasNext = rows.size() > size;
    List<SaleSummaryRow> pageRows = hasNext ? rows.subList(0, size) : rows;

    SellerSaleStatusCountsResponse counts =
        sellerSaleMapper.countSellerSalesByDisplayStatus(
            new SellerSaleCountQuery(
                sellerId, keywordLike, questionFilter, fromUtc, toUtc, nowUtc));
    if (counts == null) {
      counts = SellerSaleStatusCountsResponse.empty();
    }

    Map<Long, OrderStatusCountsResponse> orderCountsBySaleId = Map.of();
    Map<Long, QuestionCounts> questionCountsBySaleId = Map.of();
    if (!pageRows.isEmpty()) {
      List<Long> saleIds = pageRows.stream().map(SaleSummaryRow::id).toList();
      orderCountsBySaleId =
          toOrderCountsBySaleId(sellerSaleMapper.countOrdersBySaleIds(sellerId, saleIds));
      questionCountsBySaleId =
          toQuestionCountsBySaleId(sellerSaleMapper.countQuestionsBySaleIds(sellerId, saleIds));
    }

    Map<Long, OrderStatusCountsResponse> finalOrderCounts = orderCountsBySaleId;
    Map<Long, QuestionCounts> finalQuestionCounts = questionCountsBySaleId;
    List<SellerSaleIndexResponse> items =
        pageRows.stream()
            .map(row ->
                toSellerSaleIndex(
                    row,
                    now,
                    finalOrderCounts.getOrDefault(row.id(), ZERO_ORDER_COUNTS),
                    finalQuestionCounts.getOrDefault(row.id(), ZERO_QUESTION_COUNTS)))
            .toList();

    return new SellerSaleListResponse(items, page, size, hasNext, counts);
  }

  public SellerSaleOrderListResponse getSaleOrders(
      long sellerId,
      String rawSaleId,
      String rawQ,
      String rawFrom,
      String rawTo,
      String rawStatus,
      Integer rawPage,
      Integer rawSize) {
    List<FieldErrorItem> errors = new ArrayList<>();

    Long saleId = parseRequiredPositiveId(rawSaleId, "sale_id", errors);
    String keywordLike = parseKeywordLike(rawQ, errors);
    LocalDateTime fromUtc = parseOptionalOffsetDateTime(rawFrom, "from", errors);
    LocalDateTime toUtc = parseOptionalOffsetDateTime(rawTo, "to", errors);
    validateTimeRange(fromUtc, toUtc, errors);
    OrderStatus status = parseOptionalOrderStatus(rawStatus, errors);
    int page = validatePage(rawPage, errors);
    int size = validateSize(rawSize, errors);

    throwIfInvalid(errors);

    SaleSummaryRow saleRow =
        sellerSaleMapper
            .findSellerSaleSummaryById(sellerId, saleId)
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));

    Instant now = clock.instant();
    long offset = (long) (page - 1) * size;
    List<SellerOrderSummaryRow> rows =
        sellerSaleMapper.findSellerSaleOrders(
            new SellerSaleOrderQuery(
                sellerId, saleId, keywordLike, fromUtc, toUtc, status, size + 1, offset));
    boolean hasNext = rows.size() > size;
    List<SellerOrderSummaryRow> pageRows = hasNext ? rows.subList(0, size) : rows;

    List<SellerOrderSummaryResponse> items =
        pageRows.stream().map(this::toSellerOrderSummary).toList();
    OrderStatusCountsResponse counts =
        toOrderStatusCounts(
            sellerSaleMapper.countSellerSaleOrdersByStatus(
                new SellerSaleOrderCountQuery(sellerId, saleId, keywordLike, fromUtc, toUtc)));

    return new SellerSaleOrderListResponse(
        items, page, size, hasNext, toSaleSummary(saleRow, now), counts);
  }

  public SellerOrderDetailResponse getSaleOrderDetail(
      long sellerId, String rawSaleId, String rawOrderId) {
    List<FieldErrorItem> errors = new ArrayList<>();

    Long saleId = parseRequiredPositiveId(rawSaleId, "sale_id", errors);
    Long orderId = parseRequiredPositiveId(rawOrderId, "order_id", errors);

    throwIfInvalid(errors);

    SellerOrderDetailRow order =
        sellerSaleMapper
            .findSellerSaleOrderDetail(sellerId, saleId, orderId)
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));

    OrderPaymentOperationSummary latestOperation =
        sellerSaleMapper.findLatestPaymentOperation(order.id()).orElse(null);

    return toSellerOrderDetail(order, latestOperation);
  }

  public SellerSaleQuestionListResponse getSaleQuestions(
      long sellerId,
      String rawSaleId,
      String rawQ,
      String rawFrom,
      String rawTo,
      String rawAnswerStatus,
      Integer rawPage,
      Integer rawSize) {
    List<FieldErrorItem> errors = new ArrayList<>();

    Long saleId = parseRequiredPositiveId(rawSaleId, "sale_id", errors);
    String keywordLike = parseKeywordLike(rawQ, errors);
    LocalDateTime fromUtc = parseOptionalOffsetDateTime(rawFrom, "from", errors);
    LocalDateTime toUtc = parseOptionalOffsetDateTime(rawTo, "to", errors);
    validateTimeRange(fromUtc, toUtc, errors);
    String answerStatus = parseOptionalAnswerStatus(rawAnswerStatus, errors);
    int page = validatePage(rawPage, errors);
    int size = validateSize(rawSize, errors);

    throwIfInvalid(errors);

    SaleSummaryRow saleRow =
        sellerSaleMapper
            .findSellerSaleSummaryById(sellerId, saleId)
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));

    Instant now = clock.instant();
    long offset = (long) (page - 1) * size;
    List<QuestionRecord> rows =
        sellerSaleMapper.findSellerSaleQuestions(
            new SellerSaleQuestionQuery(
                sellerId, saleId, keywordLike, fromUtc, toUtc, answerStatus, size + 1, offset));
    boolean hasNext = rows.size() > size;
    List<QuestionRecord> pageRows = hasNext ? rows.subList(0, size) : rows;

    List<QuestionResponse> items =
        pageRows.stream().map(SellerSaleQueryService::toSellerQuestion).toList();
    QuestionCounts counts =
        sellerSaleMapper.countSellerSaleQuestions(
            new SellerSaleQuestionCountQuery(sellerId, saleId, keywordLike, fromUtc, toUtc));
    if (counts == null) {
      counts = ZERO_QUESTION_COUNTS;
    }

    return new SellerSaleQuestionListResponse(
        items, page, size, hasNext, toSaleSummary(saleRow, now), counts);
  }

  private SellerSaleIndexResponse toSellerSaleIndex(
      SaleSummaryRow row,
      Instant now,
      OrderStatusCountsResponse orderCounts,
      QuestionCounts questionCounts) {
    SaleSummaryResponse summary = toSaleSummary(row, now);
    return new SellerSaleIndexResponse(
        summary.id(),
        summary.productId(),
        summary.title(),
        summary.categoryId(),
        summary.seller(),
        summary.representativeImage(),
        summary.unitPrice(),
        summary.deliveryFee(),
        summary.startsAt(),
        summary.endsAt(),
        summary.displayStatus(),
        summary.remainingQuantity(),
        orderCounts,
        questionCounts);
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

  private SellerOrderDetailResponse toSellerOrderDetail(
      SellerOrderDetailRow row, OrderPaymentOperationSummary latestOperation) {
    JsonNode snapshotNode = snapshotBuilder.parseSnapshot(row.productSnapshotJson());
    String productName = snapshotBuilder.extractProductName(snapshotNode);
    SellerMaskedRecipientView recipientMasked =
        piiViewMapper.toSellerMaskedRecipient(
            row.recipientNameEnc(), row.phoneEnc(), row.roadAddressEnc(), row.detailAddressEnc());
    return new SellerOrderDetailResponse(
        Long.toString(row.id()),
        row.orderNumber(),
        Long.toString(row.saleId()),
        productName,
        row.quantity(),
        row.unitPrice(),
        row.deliveryFee(),
        row.totalAmount(),
        row.status().name(),
        row.paymentStatus().name(),
        row.allocationState().name(),
        formatUtc(row.createdAt()),
        formatUtc(row.expiresAt()),
        formatUtc(row.paidAt()),
        formatUtc(row.cancelledAt()),
        snapshotNode,
        row.dispatchNotice(),
        recipientMasked,
        OrderPaymentOperationResponse.from(latestOperation));
  }

  private SellerOrderSummaryResponse toSellerOrderSummary(SellerOrderSummaryRow row) {
    return new SellerOrderSummaryResponse(
        Long.toString(row.id()),
        row.orderNumber(),
        Long.toString(row.saleId()),
        row.productName(),
        row.quantity(),
        row.unitPrice(),
        row.deliveryFee(),
        row.totalAmount(),
        row.status().name(),
        row.paymentStatus().name(),
        row.allocationState().name(),
        formatUtc(row.createdAt()),
        formatUtc(row.expiresAt()),
        formatUtc(row.paidAt()),
        formatUtc(row.cancelledAt()),
        piiViewMapper.maskRecipientName(row.recipientNameEnc()));
  }

  private static QuestionResponse toSellerQuestion(QuestionRecord question) {
    QuestionResponse.Answer answer =
        question.answerId() == null
            ? null
            : new QuestionResponse.Answer(
                question.answerId().toString(),
                question.answerBody(),
                formatUtc(question.answerCreatedAt()),
                formatUtc(question.answerUpdatedAt()));
    return new QuestionResponse(
        Long.toString(question.id()),
        Long.toString(question.saleId()),
        new QuestionResponse.Author(Long.toString(question.authorId()), question.nickname()),
        question.title(),
        question.body(),
        answer == null ? "WAITING" : "ANSWERED",
        answer,
        formatUtc(question.createdAt()),
        formatUtc(question.updatedAt()),
        false,
        false);
  }

  private static Map<Long, OrderStatusCountsResponse> toOrderCountsBySaleId(
      List<SaleOrderStatusCountRow> rows) {
    if (rows == null || rows.isEmpty()) {
      return Map.of();
    }
    Map<Long, EnumMap<OrderStatus, Long>> grouped = new HashMap<>();
    for (SaleOrderStatusCountRow row : rows) {
      if (row.status() != null) {
        grouped
            .computeIfAbsent(row.saleId(), ignored -> new EnumMap<>(OrderStatus.class))
            .put(row.status(), row.count());
      }
    }
    Map<Long, OrderStatusCountsResponse> result = new HashMap<>(grouped.size());
    for (Map.Entry<Long, EnumMap<OrderStatus, Long>> entry : grouped.entrySet()) {
      result.put(entry.getKey(), toOrderStatusCounts(entry.getValue()));
    }
    return result;
  }

  private static Map<Long, QuestionCounts> toQuestionCountsBySaleId(
      List<SaleQuestionCountRow> rows) {
    if (rows == null || rows.isEmpty()) {
      return Map.of();
    }
    Map<Long, QuestionCounts> result = new HashMap<>(rows.size());
    for (SaleQuestionCountRow row : rows) {
      result.put(row.saleId(), new QuestionCounts(row.all(), row.waiting(), row.answered()));
    }
    return result;
  }

  private static OrderStatusCountsResponse toOrderStatusCounts(List<OrderStatusCountRow> rows) {
    Map<OrderStatus, Long> counts = new EnumMap<>(OrderStatus.class);
    if (rows != null) {
      for (OrderStatusCountRow row : rows) {
        if (row.status() != null) {
          counts.put(row.status(), row.count());
        }
      }
    }
    return toOrderStatusCounts(counts);
  }

  private static OrderStatusCountsResponse toOrderStatusCounts(Map<OrderStatus, Long> counts) {
    long paymentPending = counts.getOrDefault(OrderStatus.PAYMENT_PENDING, 0L);
    long paid = counts.getOrDefault(OrderStatus.PAID, 0L);
    long failed = counts.getOrDefault(OrderStatus.FAILED, 0L);
    long expired = counts.getOrDefault(OrderStatus.EXPIRED, 0L);
    long cancelled = counts.getOrDefault(OrderStatus.CANCELLED, 0L);
    long all = paymentPending + paid + failed + expired + cancelled;
    return new OrderStatusCountsResponse(all, paymentPending, paid, failed, expired, cancelled);
  }

  private static String formatUtc(LocalDateTime dateTime) {
    return dateTime == null ? null : ServerTime.format(dateTime.toInstant(ZoneOffset.UTC));
  }

  private static void throwIfInvalid(List<FieldErrorItem> errors) {
    if (!errors.isEmpty()) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT, CommonErrorCode.INVALID_INPUT.defaultMessage(), errors);
    }
  }

  private static Long parseRequiredPositiveId(
      String rawId, String fieldName, List<FieldErrorItem> errors) {
    if (rawId == null || !POSITIVE_ID_PATTERN.matcher(rawId).matches()) {
      errors.add(new FieldErrorItem(fieldName, "INVALID_FORMAT", "양의 정수 ID를 입력해 주세요."));
      return null;
    }
    try {
      return Long.parseLong(rawId);
    } catch (NumberFormatException ex) {
      errors.add(new FieldErrorItem(fieldName, "INVALID_FORMAT", "허용 범위를 벗어난 ID입니다."));
      return null;
    }
  }

  private static String parseKeywordLike(String rawQ, List<FieldErrorItem> errors) {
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

  private static SaleDisplayStatus parseOptionalDisplayStatus(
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

  private static SellerQuestionFilter parseQuestionFilter(
      String rawQuestionFilter, List<FieldErrorItem> errors) {
    SellerQuestionFilter parsed = SellerQuestionFilter.parse(rawQuestionFilter).orElse(null);
    if (parsed == null) {
      errors.add(
          new FieldErrorItem(
              "question_filter",
              "INVALID_VALUE",
              "question_filter는 ALL, HAS_WAITING, HAS_ANSWERED 중 하나여야 합니다."));
      return SellerQuestionFilter.ALL;
    }
    return parsed;
  }

  private static OrderStatus parseOptionalOrderStatus(
      String rawStatus, List<FieldErrorItem> errors) {
    if (rawStatus == null || rawStatus.isBlank()) {
      return null;
    }
    try {
      return OrderStatus.valueOf(rawStatus.trim());
    } catch (IllegalArgumentException ex) {
      errors.add(new FieldErrorItem("status", "INVALID_VALUE", "유효하지 않은 주문 상태입니다."));
      return null;
    }
  }

  private static String parseOptionalAnswerStatus(
      String rawAnswerStatus, List<FieldErrorItem> errors) {
    if (rawAnswerStatus == null || rawAnswerStatus.isBlank()) {
      return null;
    }
    String trimmed = rawAnswerStatus.trim();
    if ("WAITING".equals(trimmed) || "ANSWERED".equals(trimmed)) {
      return trimmed;
    }
    errors.add(
        new FieldErrorItem(
            "answer_status", "INVALID_VALUE", "answer_status는 WAITING 또는 ANSWERED여야 합니다."));
    return null;
  }

  private static LocalDateTime parseOptionalOffsetDateTime(
      String rawValue, String fieldName, List<FieldErrorItem> errors) {
    if (rawValue == null || rawValue.isBlank()) {
      return null;
    }
    try {
      OffsetDateTime parsed = OffsetDateTime.parse(rawValue.trim());
      return parsed
          .withOffsetSameInstant(ZoneOffset.UTC)
          .toLocalDateTime()
          .truncatedTo(ChronoUnit.MICROS);
    } catch (DateTimeParseException ex) {
      errors.add(
          new FieldErrorItem(fieldName, "INVALID_FORMAT", "ISO 8601 오프셋을 포함한 시각 형식이어야 합니다."));
      return null;
    }
  }

  private static void validateTimeRange(
      LocalDateTime fromUtc, LocalDateTime toUtc, List<FieldErrorItem> errors) {
    if (fromUtc != null && toUtc != null && !fromUtc.isBefore(toUtc)) {
      errors.add(new FieldErrorItem("to", "INVALID_RANGE", "종료 시각은 시작 시각보다 뒤여야 합니다."));
    }
  }

  private static int validatePage(Integer rawPage, List<FieldErrorItem> errors) {
    if (rawPage == null) {
      return DEFAULT_PAGE;
    }
    if (rawPage < 1) {
      errors.add(new FieldErrorItem("page", "OUT_OF_RANGE", "page는 1 이상이어야 합니다."));
      return DEFAULT_PAGE;
    }
    return rawPage;
  }

  private static int validateSize(Integer rawSize, List<FieldErrorItem> errors) {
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
