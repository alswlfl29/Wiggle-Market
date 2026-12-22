package com.ssafy.market.order.service;

import com.ssafy.market.common.crypto.PiiCipher;
import com.ssafy.market.common.crypto.PiiNormalizer;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.common.masking.BuyerOrderAddressView;
import com.ssafy.market.common.masking.PiiViewMapper;
import com.ssafy.market.common.web.ServerTime;
import com.ssafy.market.meta.domain.CategoryNoticeField;
import com.ssafy.market.meta.mapper.CategoryPolicyMapper;
import com.ssafy.market.order.domain.NewOrder;
import com.ssafy.market.order.domain.NormalizedOrderAddress;
import com.ssafy.market.order.domain.OrderAllocationState;
import com.ssafy.market.order.domain.OrderListQuery;
import com.ssafy.market.order.domain.OrderPaymentOperationSummary;
import com.ssafy.market.order.domain.OrderProductImageRow;
import com.ssafy.market.order.domain.OrderProductSnapshotSource;
import com.ssafy.market.order.domain.OrderRecord;
import com.ssafy.market.order.domain.OrderReservation;
import com.ssafy.market.order.domain.OrderReservationLookup;
import com.ssafy.market.order.domain.OrderReservationState;
import com.ssafy.market.order.domain.OrderSaleLockTarget;
import com.ssafy.market.order.domain.OrderStatus;
import com.ssafy.market.order.domain.OrderStatusCountRow;
import com.ssafy.market.order.domain.OrderSummaryRow;
import com.ssafy.market.order.domain.PaymentProvider;
import com.ssafy.market.order.domain.PaymentStatus;
import com.ssafy.market.order.dto.request.CreateOrderRequest;
import com.ssafy.market.order.dto.request.OrderAddressRequest;
import com.ssafy.market.order.dto.response.OrderDetailResponse;
import com.ssafy.market.order.dto.response.OrderListResponse;
import com.ssafy.market.order.dto.response.OrderPaymentOperationResponse;
import com.ssafy.market.order.dto.response.OrderResultResponse;
import com.ssafy.market.order.dto.response.OrderStatusCountsResponse;
import com.ssafy.market.order.dto.response.OrderSummaryResponse;
import com.ssafy.market.order.error.OrderErrorCode;
import com.ssafy.market.order.mapper.OrderMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;
import tools.jackson.databind.JsonNode;

@Service
@Profile("!bootstrap")
@RequiredArgsConstructor
public class OrderService {

  private static final long MAX_MONEY_AMOUNT = 10_000_000L;
  private static final int MAX_LOCK_RETRY_ATTEMPTS = 3;
  private static final int DEFAULT_NEXT_CHECK_AFTER_SECONDS = 5;
  private static final int DEFAULT_PAGE = 1;
  private static final int DEFAULT_SIZE = 20;
  private static final int MAX_SIZE = 100;
  private static final Pattern POSITIVE_ID_PATTERN = Pattern.compile("^[1-9][0-9]*$");
  private static final Pattern UUID_PATTERN =
      Pattern.compile(
          "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");
  private static final Pattern PHONE_PATTERN = Pattern.compile("^[0-9]{9,11}$");
  private static final Pattern POSTAL_CODE_PATTERN = Pattern.compile("^[0-9]{5}$");
  private static final DateTimeFormatter ORDER_NUMBER_DATE_FORMAT =
      DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);

  private final OrderMapper orderMapper;
  private final CategoryPolicyMapper categoryPolicyMapper;
  private final OrderProductSnapshotBuilder snapshotBuilder;
  private final PiiCipher piiCipher;
  private final PiiViewMapper piiViewMapper;
  private final TransactionOperations transactionOperations;
  private final Clock clock;

  public OrderResult createOrder(long buyerId, CreateOrderRequest request) {
    String clientRequestId = normalizeUuid(request.clientRequestId());
    long reservationId = parsePositiveId(request.reservationId(), "reservation_id");
    long saleId = parsePositiveId(request.saleId(), "sale_id");
    int quantity = request.quantity();
    NormalizedOrderAddress normalizedAddress = normalizeAndValidateAddress(request.address());

    Optional<OrderRecord> preExisting =
        orderMapper.findByBuyerIdAndClientRequestId(buyerId, clientRequestId);
    if (preExisting.isPresent()) {
      return resolveExisting(preExisting.get(), reservationId, saleId, quantity, normalizedAddress);
    }

    OrderReservationLookup lookup =
        orderMapper
            .findReservationLookupById(reservationId)
            .filter(r -> r.buyerId() == buyerId)
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));

    long lockedSaleId = lookup.saleId();

    for (int attempt = 1; attempt <= MAX_LOCK_RETRY_ATTEMPTS; attempt++) {
      try {
        return transactionOperations.execute(status ->
            convertReservationAtomically(
                buyerId,
                lockedSaleId,
                reservationId,
                saleId,
                quantity,
                clientRequestId,
                normalizedAddress));
      } catch (DuplicateKeyException ex) {
        Optional<OrderRecord> existing =
            orderMapper.findByBuyerIdAndClientRequestId(buyerId, clientRequestId);
        if (existing.isPresent()) {
          return resolveExisting(
              existing.get(), reservationId, saleId, quantity, normalizedAddress);
        }
        throw new ApiException(OrderErrorCode.RESERVATION_NOT_AVAILABLE);
      } catch (PessimisticLockingFailureException ex) {
        Optional<OrderRecord> existingAfterRollback =
            orderMapper.findByBuyerIdAndClientRequestId(buyerId, clientRequestId);
        if (existingAfterRollback.isPresent()) {
          return resolveExisting(
              existingAfterRollback.get(), reservationId, saleId, quantity, normalizedAddress);
        }
        if (attempt == MAX_LOCK_RETRY_ATTEMPTS) {
          throw new ApiException(CommonErrorCode.SERVICE_UNAVAILABLE);
        }
      }
    }
    throw new ApiException(CommonErrorCode.SERVICE_UNAVAILABLE);
  }

  public OrderResultResponse getOrderByClientRequestId(long buyerId, String rawClientRequestId) {
    String clientRequestId = normalizeUuid(rawClientRequestId);
    OrderRecord order =
        orderMapper
            .findByBuyerIdAndClientRequestId(buyerId, clientRequestId)
            .orElseThrow(() -> new ApiException(CommonErrorCode.ORDER_REQUEST_NOT_FOUND));
    return buildOrderResultResponse(order);
  }

  @Transactional(readOnly = true)
  public OrderListResponse getMyOrders(
      long buyerId,
      String rawStatus,
      String rawFrom,
      String rawTo,
      Integer rawPage,
      Integer rawSize) {
    List<FieldErrorItem> errors = new ArrayList<>();

    OrderStatus status = parseOptionalStatus(rawStatus, errors);
    LocalDateTime fromUtc = parseOptionalOffsetDateTime(rawFrom, "from", errors);
    LocalDateTime toUtc = parseOptionalOffsetDateTime(rawTo, "to", errors);
    if (fromUtc != null && toUtc != null && !fromUtc.isBefore(toUtc)) {
      errors.add(new FieldErrorItem("to", "INVALID_RANGE", "종료 시각은 시작 시각보다 뒤여야 합니다."));
    }
    int page = validatePage(rawPage, errors);
    int size = validateSize(rawSize, errors);

    if (!errors.isEmpty()) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT, CommonErrorCode.INVALID_INPUT.defaultMessage(), errors);
    }

    long offset = (long) (page - 1) * size;
    OrderListQuery query = new OrderListQuery(buyerId, status, fromUtc, toUtc, size + 1, offset);
    List<OrderSummaryRow> rows = orderMapper.findMyOrderSummaries(query);
    boolean hasNext = rows.size() > size;
    List<OrderSummaryRow> pageRows = hasNext ? rows.subList(0, size) : rows;
    List<OrderSummaryResponse> items = pageRows.stream().map(OrderService::toOrderSummary).toList();

    List<OrderStatusCountRow> countRows =
        orderMapper.countMyOrdersByStatus(buyerId, fromUtc, toUtc);
    OrderStatusCountsResponse counts = toStatusCounts(countRows);

    return new OrderListResponse(items, page, size, hasNext, counts);
  }

  @Transactional(readOnly = true)
  public OrderDetailResponse getMyOrderDetail(long buyerId, String rawOrderId) {
    long orderId = parsePositiveId(rawOrderId, "order_id");
    OrderRecord order =
        orderMapper
            .findByIdAndBuyerId(orderId, buyerId)
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));
    OrderPaymentOperationSummary latestOperation =
        orderMapper.findLatestPaymentOperation(order.id()).orElse(null);
    List<String> activeOperationKinds = orderMapper.findActivePaymentOperationKinds(order.id());
    return buildOrderDetailResponse(order, latestOperation, activeOperationKinds);
  }

  private OrderResult convertReservationAtomically(
      long buyerId,
      long lockedSaleId,
      long reservationId,
      long saleId,
      int quantity,
      String clientRequestId,
      NormalizedOrderAddress address) {
    // Lock order: sales -> sale_member_usage -> order_reservations -> orders
    OrderSaleLockTarget sale =
        orderMapper
            .lockSaleById(lockedSaleId)
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));

    orderMapper
        .lockSaleMemberUsage(lockedSaleId, buyerId)
        .orElseThrow(() -> new ApiException(CommonErrorCode.INTERNAL_ERROR));

    OrderReservation reservation =
        orderMapper
            .lockReservationById(reservationId)
            .filter(r -> r.buyerId() == buyerId)
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));

    Optional<OrderRecord> lockedExisting =
        orderMapper.findByBuyerIdAndClientRequestId(buyerId, clientRequestId);
    if (lockedExisting.isPresent()) {
      return resolveExisting(lockedExisting.get(), reservationId, saleId, quantity, address);
    }

    if (reservation.clientRequestId().equalsIgnoreCase(clientRequestId)) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          CommonErrorCode.INVALID_INPUT.defaultMessage(),
          List.of(
              new FieldErrorItem(
                  "client_request_id", "INVALID_VALUE", "주문 요청 식별자는 재고 확보 요청 식별자와 달라야 합니다.")));
    }

    if (reservation.state() != OrderReservationState.HELD) {
      throw new ApiException(OrderErrorCode.RESERVATION_NOT_AVAILABLE);
    }

    LocalDateTime now =
        LocalDateTime.ofInstant(Instant.now(clock).truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
    if (now.isBefore(reservation.createdAt())) {
      now = reservation.createdAt();
    }
    if (!now.isBefore(reservation.expiresAt())) {
      throw new ApiException(OrderErrorCode.RESERVATION_EXPIRED);
    }

    if (reservation.saleId() != saleId || reservation.quantity() != quantity) {
      throw new ApiException(OrderErrorCode.RESERVATION_MISMATCH);
    }

    long totalAmount = calculateServerTotalAmount(sale.unitPrice(), quantity, sale.deliveryFee());

    OrderProductSnapshotSource productSource =
        orderMapper
            .findProductSnapshotSource(sale.productId())
            .orElseThrow(() -> new ApiException(CommonErrorCode.INTERNAL_ERROR));
    List<OrderProductImageRow> galleryRows = orderMapper.findProductGalleryImages(sale.productId());
    List<CategoryNoticeField> noticeFields =
        categoryPolicyMapper.findNoticeFieldsByCategoryId(productSource.categoryId());
    String productSnapshotJson =
        snapshotBuilder.buildSnapshotJson(productSource, galleryRows, noticeFields);

    int consumed = orderMapper.consumeReservation(reservationId, now);
    if (consumed != 1) {
      throw new ApiException(OrderErrorCode.RESERVATION_NOT_AVAILABLE);
    }

    boolean noCharge = totalAmount == 0L;
    OrderStatus orderStatus = noCharge ? OrderStatus.PAID : OrderStatus.PAYMENT_PENDING;
    OrderAllocationState allocationState =
        noCharge ? OrderAllocationState.SOLD : OrderAllocationState.HELD;
    PaymentProvider paymentProvider =
        noCharge ? PaymentProvider.NO_CHARGE : PaymentProvider.TOSS_TEST;
    PaymentStatus paymentStatus = noCharge ? PaymentStatus.SUCCEEDED : PaymentStatus.READY;
    LocalDateTime paidAt = noCharge ? now : null;

    String orderNumber = generateOrderNumber(now, reservationId);

    NewOrder newOrder =
        new NewOrder(
            reservationId,
            orderNumber,
            saleId,
            buyerId,
            clientRequestId,
            sale.unitPrice(),
            quantity,
            sale.deliveryFee(),
            totalAmount,
            productSnapshotJson,
            sale.dispatchNotice(),
            orderStatus,
            allocationState,
            reservation.expiresAt(),
            paidAt,
            paymentProvider,
            paymentStatus,
            piiCipher.encrypt(address.recipientName()),
            piiCipher.encrypt(address.phone()),
            address.postalCode(),
            piiCipher.encrypt(address.roadAddress()),
            address.detailAddress() == null ? null : piiCipher.encrypt(address.detailAddress()),
            address.deliveryRequest() == null ? null : piiCipher.encrypt(address.deliveryRequest()),
            now);
    orderMapper.insertOrder(newOrder);

    if (noCharge) {
      int saleUpdated = orderMapper.moveSaleHeldToSold(saleId, quantity);
      int memberUpdated = orderMapper.moveMemberHeldToPaid(saleId, buyerId, quantity);
      if (saleUpdated != 1 || memberUpdated != 1) {
        throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
      }
    }

    OrderRecord created = newOrder.toOrderRecord();
    return new OrderResult(buildOrderResultResponse(created, null, List.of()), true);
  }

  private OrderResult resolveExisting(
      OrderRecord existing,
      long reservationId,
      long saleId,
      int quantity,
      NormalizedOrderAddress address) {
    if (!matchesNormalizedInput(existing, reservationId, saleId, quantity, address)) {
      throw new ApiException(CommonErrorCode.IDEMPOTENCY_CONFLICT);
    }
    return new OrderResult(buildOrderResultResponse(existing), false);
  }

  private boolean matchesNormalizedInput(
      OrderRecord existing,
      long reservationId,
      long saleId,
      int quantity,
      NormalizedOrderAddress address) {
    return existing.reservationId() == reservationId
        && existing.saleId() == saleId
        && existing.quantity() == quantity
        && Objects.equals(existing.postalCode(), address.postalCode())
        && PiiNormalizer.matchesNormalizedText(
            piiCipher, existing.recipientNameEnc(), address.recipientName())
        && PiiNormalizer.matchesNormalizedPhone(piiCipher, existing.phoneEnc(), address.phone())
        && PiiNormalizer.matchesNormalizedText(
            piiCipher, existing.roadAddressEnc(), address.roadAddress())
        && PiiNormalizer.matchesNormalizedText(
            piiCipher, existing.detailAddressEnc(), address.detailAddress())
        && PiiNormalizer.matchesNormalizedText(
            piiCipher, existing.deliveryRequestEnc(), address.deliveryRequest());
  }

  OrderResultResponse buildOrderResultResponse(OrderRecord order) {
    return buildOrderResultResponse(order, null);
  }

  OrderResultResponse buildOrderResultResponse(
      OrderRecord order, Integer nextCheckAfterSecondsOverride) {
    OrderPaymentOperationSummary latestOperation =
        orderMapper.findLatestPaymentOperation(order.id()).orElse(null);
    List<String> activeOperationKinds = orderMapper.findActivePaymentOperationKinds(order.id());
    return buildOrderResultResponse(
        order, latestOperation, activeOperationKinds, nextCheckAfterSecondsOverride);
  }

  OrderResultResponse buildCheckRequiredResultResponse(
      OrderRecord order, int nextCheckAfterSeconds) {
    OrderPaymentOperationSummary latestOperation =
        orderMapper.findLatestPaymentOperation(order.id()).orElse(null);
    List<String> activeOperationKinds = orderMapper.findActivePaymentOperationKinds(order.id());
    OrderDetailResponse detail =
        buildOrderDetailResponse(order, latestOperation, activeOperationKinds);
    return new OrderResultResponse(detail, "CHECK_REQUIRED", nextCheckAfterSeconds);
  }

  private OrderResultResponse buildOrderResultResponse(
      OrderRecord order,
      OrderPaymentOperationSummary latestOperation,
      List<String> activeOperationKinds) {
    return buildOrderResultResponse(order, latestOperation, activeOperationKinds, null);
  }

  private OrderResultResponse buildOrderResultResponse(
      OrderRecord order,
      OrderPaymentOperationSummary latestOperation,
      List<String> activeOperationKinds,
      Integer nextCheckAfterSecondsOverride) {
    OrderDetailResponse detail =
        buildOrderDetailResponse(order, latestOperation, activeOperationKinds);
    LocalDateTime nowUtc =
        LocalDateTime.ofInstant(Instant.now(clock).truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
    String result = resolveResultCode(order, nowUtc);
    Integer nextCheckAfterSeconds =
        "CHECK_REQUIRED".equals(result)
            ? (nextCheckAfterSecondsOverride != null
                ? nextCheckAfterSecondsOverride
                : DEFAULT_NEXT_CHECK_AFTER_SECONDS)
            : null;
    return new OrderResultResponse(detail, result, nextCheckAfterSeconds);
  }

  private OrderDetailResponse buildOrderDetailResponse(
      OrderRecord order,
      OrderPaymentOperationSummary latestOperation,
      List<String> activeOperationKinds) {
    JsonNode snapshotNode = snapshotBuilder.parseSnapshot(order.productSnapshotJson());
    String productName = snapshotBuilder.extractProductName(snapshotNode);
    BuyerOrderAddressView addressView =
        piiViewMapper.toBuyerOrderAddress(
            order.recipientNameEnc(),
            order.phoneEnc(),
            order.postalCode(),
            order.roadAddressEnc(),
            order.detailAddressEnc(),
            order.deliveryRequestEnc());

    List<String> activeKinds = activeOperationKinds == null ? List.of() : activeOperationKinds;
    boolean hasActiveApprove = activeKinds.contains("APPROVE");
    boolean hasActiveCancel = activeKinds.contains("CANCEL");

    LocalDateTime nowUtc =
        LocalDateTime.ofInstant(Instant.now(clock).truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);

    boolean canPay =
        order.totalAmount() > 0L
            && order.status() == OrderStatus.PAYMENT_PENDING
            && order.paymentStatus() == PaymentStatus.READY
            && order.allocationState() == OrderAllocationState.HELD
            && !hasActiveApprove
            && nowUtc.isBefore(order.expiresAt());

    boolean isNormalCancellable =
        order.allocationState() == OrderAllocationState.SOLD && order.cancelOrigin() == null;
    boolean isLateApprovalRetryCancellable =
        order.paymentProvider() == PaymentProvider.TOSS_TEST
            && (order.allocationState() == OrderAllocationState.HELD
                || order.allocationState() == OrderAllocationState.RELEASED)
            && "SYSTEM_LATE_APPROVAL".equals(order.cancelOrigin())
            && order.paymentKey() != null
            && !order.paymentKey().isBlank();
    boolean canCancel =
        order.status() == OrderStatus.PAID
            && order.paymentStatus() == PaymentStatus.SUCCEEDED
            && (isNormalCancellable || isLateApprovalRetryCancellable)
            && !hasActiveCancel;

    boolean requiresResultCheck =
        order.paymentStatus() == PaymentStatus.APPROVING
            || order.paymentStatus() == PaymentStatus.APPROVAL_UNKNOWN
            || order.paymentStatus() == PaymentStatus.CANCELLING
            || order.paymentStatus() == PaymentStatus.CANCEL_UNKNOWN
            || hasActiveApprove
            || hasActiveCancel;

    String nextAction = resolveNextAction(order.status(), canPay, requiresResultCheck);

    return new OrderDetailResponse(
        String.valueOf(order.id()),
        order.orderNumber(),
        String.valueOf(order.saleId()),
        productName,
        order.quantity(),
        order.unitPrice(),
        order.deliveryFee(),
        order.totalAmount(),
        order.status().name(),
        order.paymentProvider().name(),
        order.paymentStatus().name(),
        order.allocationState().name(),
        order.cancelOrigin(),
        formatUtc(order.createdAt()),
        formatUtc(order.updatedAt()),
        formatUtc(order.expiresAt()),
        formatUtc(order.paidAt()),
        formatUtc(order.cancelledAt()),
        snapshotNode,
        order.dispatchNotice(),
        addressView,
        OrderPaymentOperationResponse.from(latestOperation),
        canPay,
        canCancel,
        requiresResultCheck,
        nextAction,
        List.of());
  }

  private static String resolveNextAction(
      OrderStatus status, boolean canPay, boolean requiresResultCheck) {
    if (requiresResultCheck) {
      return "CHECK_RESULT";
    }
    if (canPay) {
      return "PAY";
    }
    if (status == OrderStatus.PAID) {
      return "VIEW_ORDER";
    }
    if (status == OrderStatus.FAILED
        || status == OrderStatus.EXPIRED
        || status == OrderStatus.PAYMENT_PENDING) {
      return "RETRY_PURCHASE";
    }
    return "NONE";
  }

  private static OrderSummaryResponse toOrderSummary(OrderSummaryRow row) {
    return new OrderSummaryResponse(
        String.valueOf(row.id()),
        row.orderNumber(),
        String.valueOf(row.saleId()),
        row.productName(),
        row.quantity(),
        row.unitPrice(),
        row.deliveryFee(),
        row.totalAmount(),
        row.status().name(),
        row.paymentProvider().name(),
        row.paymentStatus().name(),
        row.allocationState().name(),
        row.cancelOrigin(),
        formatUtc(row.createdAt()),
        formatUtc(row.updatedAt()),
        formatUtc(row.expiresAt()),
        formatUtc(row.paidAt()),
        formatUtc(row.cancelledAt()));
  }

  private static OrderStatusCountsResponse toStatusCounts(List<OrderStatusCountRow> rows) {
    Map<OrderStatus, Long> counts = new EnumMap<>(OrderStatus.class);
    if (rows != null) {
      for (OrderStatusCountRow row : rows) {
        if (row.status() != null) {
          counts.put(row.status(), row.count());
        }
      }
    }
    long paymentPending = counts.getOrDefault(OrderStatus.PAYMENT_PENDING, 0L);
    long paid = counts.getOrDefault(OrderStatus.PAID, 0L);
    long failed = counts.getOrDefault(OrderStatus.FAILED, 0L);
    long expired = counts.getOrDefault(OrderStatus.EXPIRED, 0L);
    long cancelled = counts.getOrDefault(OrderStatus.CANCELLED, 0L);
    long all = paymentPending + paid + failed + expired + cancelled;
    return new OrderStatusCountsResponse(all, paymentPending, paid, failed, expired, cancelled);
  }

  private static OrderStatus parseOptionalStatus(String rawStatus, List<FieldErrorItem> errors) {
    if (rawStatus == null || rawStatus.isBlank()) {
      return null;
    }
    String trimmed = rawStatus.trim();
    try {
      return OrderStatus.valueOf(trimmed);
    } catch (IllegalArgumentException ex) {
      errors.add(new FieldErrorItem("status", "INVALID_VALUE", "유효하지 않은 주문 상태입니다."));
      return null;
    }
  }

  private static LocalDateTime parseOptionalOffsetDateTime(
      String rawValue, String fieldName, List<FieldErrorItem> errors) {
    if (rawValue == null || rawValue.isBlank()) {
      return null;
    }
    String trimmed = rawValue.trim();
    try {
      OffsetDateTime parsed = OffsetDateTime.parse(trimmed);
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

  private static int validatePage(Integer rawPage, List<FieldErrorItem> errors) {
    if (rawPage == null) {
      return DEFAULT_PAGE;
    }
    if (rawPage < 1) {
      errors.add(new FieldErrorItem("page", "OUT_OF_RANGE", "페이지는 1 이상이어야 합니다."));
      return DEFAULT_PAGE;
    }
    return rawPage;
  }

  private static int validateSize(Integer rawSize, List<FieldErrorItem> errors) {
    if (rawSize == null) {
      return DEFAULT_SIZE;
    }
    if (rawSize < 1 || rawSize > MAX_SIZE) {
      errors.add(new FieldErrorItem("size", "OUT_OF_RANGE", "조회 크기는 1 이상 100 이하여야 합니다."));
      return DEFAULT_SIZE;
    }
    return rawSize;
  }

  private static String resolveResultCode(OrderRecord order, LocalDateTime nowUtc) {
    return switch (order.status()) {
      case PAYMENT_PENDING -> {
        if (order.paymentStatus() == PaymentStatus.READY) {
          yield nowUtc.isBefore(order.expiresAt()) ? "READY" : "EXPIRED";
        }
        yield "CHECK_REQUIRED";
      }
      case PAID ->
          (order.paymentStatus() == PaymentStatus.CANCELLING
                  || order.paymentStatus() == PaymentStatus.CANCEL_UNKNOWN)
              ? "CHECK_REQUIRED"
              : "CONFIRMED";
      case FAILED -> "FAILED";
      case EXPIRED -> "EXPIRED";
      case CANCELLED -> "CANCELLED";
    };
  }

  private static long calculateServerTotalAmount(long unitPrice, int quantity, long deliveryFee) {
    try {
      long itemsTotal = Math.multiplyExact(unitPrice, quantity);
      long total = Math.addExact(itemsTotal, deliveryFee);
      if (total < 0L || total > MAX_MONEY_AMOUNT) {
        throw new ApiException(OrderErrorCode.PAYMENT_AMOUNT_MISMATCH);
      }
      return total;
    } catch (ArithmeticException ex) {
      throw new ApiException(OrderErrorCode.PAYMENT_AMOUNT_MISMATCH);
    }
  }

  private static String generateOrderNumber(LocalDateTime nowUtc, long reservationId) {
    String datePart = ORDER_NUMBER_DATE_FORMAT.format(nowUtc.toInstant(ZoneOffset.UTC));
    return String.format(Locale.ROOT, "TEST-%s-%06d", datePart, reservationId);
  }

  private static String formatUtc(LocalDateTime dateTime) {
    return dateTime == null ? null : ServerTime.format(dateTime.toInstant(ZoneOffset.UTC));
  }

  private static String normalizeUuid(String rawUuid) {
    if (rawUuid == null) {
      throw invalidField("client_request_id", "INVALID_FORMAT", "올바른 UUID 형식이어야 합니다.");
    }
    String trimmed = rawUuid.trim();
    if (!UUID_PATTERN.matcher(trimmed).matches()) {
      throw invalidField("client_request_id", "INVALID_FORMAT", "올바른 UUID 형식이어야 합니다.");
    }
    return trimmed.toLowerCase(Locale.ROOT);
  }

  private static long parsePositiveId(String rawId, String fieldName) {
    if (rawId == null || !POSITIVE_ID_PATTERN.matcher(rawId).matches()) {
      throw invalidField(fieldName, "INVALID_FORMAT", "양의 정수 식별자를 입력해 주세요.");
    }
    try {
      long parsed = Long.parseLong(rawId);
      if (parsed <= 0) {
        throw invalidField(fieldName, "INVALID_FORMAT", "양의 정수 식별자를 입력해 주세요.");
      }
      return parsed;
    } catch (NumberFormatException ex) {
      throw invalidField(fieldName, "INVALID_FORMAT", "양의 정수 식별자를 입력해 주세요.");
    }
  }

  private static NormalizedOrderAddress normalizeAndValidateAddress(OrderAddressRequest request) {
    List<FieldErrorItem> errors = new ArrayList<>();

    String recipientName = PiiNormalizer.normalizeText(request.recipientName());
    if (recipientName == null) {
      errors.add(new FieldErrorItem("address.recipient_name", "REQUIRED", "수령인 이름은 필수입니다."));
    } else if (codePointLength(recipientName) > 100) {
      errors.add(
          new FieldErrorItem(
              "address.recipient_name", "INVALID_LENGTH", "수령인 이름은 100자 이하로 입력해 주세요."));
    }

    String phone = PiiNormalizer.normalizePhone(request.phone());
    if (phone == null || !PHONE_PATTERN.matcher(phone).matches()) {
      errors.add(new FieldErrorItem("address.phone", "INVALID_FORMAT", "연락처는 숫자 9~11자리로 입력해 주세요."));
    }

    String postalCode = PiiNormalizer.normalizeText(request.postalCode());
    if (postalCode == null || !POSTAL_CODE_PATTERN.matcher(postalCode).matches()) {
      errors.add(
          new FieldErrorItem("address.postal_code", "INVALID_FORMAT", "우편번호는 숫자 5자리로 입력해 주세요."));
    }

    String roadAddress = PiiNormalizer.normalizeText(request.roadAddress());
    if (roadAddress == null) {
      errors.add(new FieldErrorItem("address.road_address", "REQUIRED", "도로명 주소는 필수입니다."));
    } else if (codePointLength(roadAddress) > 200) {
      errors.add(
          new FieldErrorItem(
              "address.road_address", "INVALID_LENGTH", "도로명 주소는 200자 이하로 입력해 주세요."));
    }

    String detailAddress = PiiNormalizer.normalizeText(request.detailAddress());
    if (detailAddress != null && codePointLength(detailAddress) > 200) {
      errors.add(
          new FieldErrorItem(
              "address.detail_address", "INVALID_LENGTH", "상세 주소는 200자 이하로 입력해 주세요."));
    }

    String deliveryRequest = PiiNormalizer.normalizeText(request.deliveryRequest());
    if (deliveryRequest != null && codePointLength(deliveryRequest) > 500) {
      errors.add(
          new FieldErrorItem(
              "address.delivery_request", "INVALID_LENGTH", "배송 요청사항은 500자 이하로 입력해 주세요."));
    }

    if (!errors.isEmpty()) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT, CommonErrorCode.INVALID_INPUT.defaultMessage(), errors);
    }

    return new NormalizedOrderAddress(
        recipientName, phone, postalCode, roadAddress, detailAddress, deliveryRequest);
  }

  private static int codePointLength(String value) {
    return value.codePointCount(0, value.length());
  }

  private static ApiException invalidField(String field, String code, String message) {
    return new ApiException(
        CommonErrorCode.INVALID_INPUT,
        CommonErrorCode.INVALID_INPUT.defaultMessage(),
        List.of(new FieldErrorItem(field, code, message)));
  }
}
