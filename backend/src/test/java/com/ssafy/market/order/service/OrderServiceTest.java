package com.ssafy.market.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.market.common.crypto.AesGcmPiiCipher;
import com.ssafy.market.common.crypto.PiiCipher;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.masking.PiiViewMapper;
import com.ssafy.market.meta.domain.CategoryNoticeField;
import com.ssafy.market.meta.domain.FieldValueType;
import com.ssafy.market.meta.mapper.CategoryPolicyMapper;
import com.ssafy.market.order.domain.NewOrder;
import com.ssafy.market.order.domain.OrderAllocationState;
import com.ssafy.market.order.domain.OrderPaymentOperationSummary;
import com.ssafy.market.order.domain.OrderProductImageRow;
import com.ssafy.market.order.domain.OrderProductSnapshotSource;
import com.ssafy.market.order.domain.OrderRecord;
import com.ssafy.market.order.domain.OrderReservation;
import com.ssafy.market.order.domain.OrderReservationLookup;
import com.ssafy.market.order.domain.OrderReservationState;
import com.ssafy.market.order.domain.OrderSaleLockTarget;
import com.ssafy.market.order.domain.OrderStatus;
import com.ssafy.market.order.domain.PaymentProvider;
import com.ssafy.market.order.domain.PaymentStatus;
import com.ssafy.market.order.domain.SaleMemberUsage;
import com.ssafy.market.order.dto.request.CreateOrderRequest;
import com.ssafy.market.order.dto.request.OrderAddressRequest;
import com.ssafy.market.order.dto.response.OrderResultResponse;
import com.ssafy.market.order.error.OrderErrorCode;
import com.ssafy.market.order.mapper.OrderMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionOperations;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

  private static final String TEST_PII_KEY =
      Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());
  private static final String RSV_UUID = "11111111-2222-3333-4444-555555555555";
  private static final String ORDER_UUID = "9a6800ca-a971-4a47-9b8d-d79d62c012c0";
  private static final Instant FIXED_NOW = Instant.parse("2026-12-14T01:05:00Z");
  private static final LocalDateTime RSV_CREATED = LocalDateTime.of(2026, 12, 14, 1, 0, 0);
  private static final LocalDateTime RSV_EXPIRES = RSV_CREATED.plusMinutes(30);

  @Mock private OrderMapper orderMapper;
  @Mock private CategoryPolicyMapper categoryPolicyMapper;

  private PiiCipher piiCipher;
  private OrderService orderService;

  @BeforeEach
  void setUp() {
    piiCipher = new AesGcmPiiCipher(TEST_PII_KEY, true);
    PiiViewMapper piiViewMapper = new PiiViewMapper(piiCipher);
    JsonMapper jsonMapper = JsonMapper.builder().build();
    OrderProductSnapshotBuilder snapshotBuilder =
        new OrderProductSnapshotBuilder(jsonMapper, piiViewMapper);
    orderService =
        new OrderService(
            orderMapper,
            categoryPolicyMapper,
            snapshotBuilder,
            piiCipher,
            piiViewMapper,
            TransactionOperations.withoutTransaction(),
            Clock.fixed(FIXED_NOW, ZoneOffset.UTC));
  }

  @Test
  void convertsValidReservationToPaidPendingOrderWithSingleDeliveryFeeAndEncryptedAddress() {
    stubValidConversionFixtures(24_000L, 3_000L, 2);

    CreateOrderRequest request =
        new CreateOrderRequest(
            ORDER_UUID,
            "901",
            "801",
            2,
            new OrderAddressRequest(
                "  김예시 ",
                "010-1234-5678",
                "06236",
                "서울특별시 강남구 테헤란로 100",
                "101동 1001호",
                "문 앞에 놓아 주세요."),
            true);

    OrderResult result = orderService.createOrder(7L, request);

    assertThat(result.created()).isTrue();
    OrderResultResponse body = result.response();
    assertThat(body.result()).isEqualTo("READY");
    assertThat(body.nextCheckAfterSeconds()).isNull();
    assertThat(body.order().id()).isEqualTo("5001");
    assertThat(body.order().orderNumber()).isEqualTo("TEST-20261214-000901");
    assertThat(body.order().unitPrice()).isEqualTo(24_000L);
    assertThat(body.order().quantity()).isEqualTo(2);
    assertThat(body.order().deliveryFee()).isEqualTo(3_000L);
    assertThat(body.order().totalAmount()).isEqualTo(51_000L);
    assertThat(body.order().status()).isEqualTo("PAYMENT_PENDING");
    assertThat(body.order().paymentStatus()).isEqualTo("READY");
    assertThat(body.order().allocationState()).isEqualTo("HELD");
    assertThat(body.order().expiresAt()).isEqualTo("2026-12-14T01:30:00.000000Z");
    assertThat(body.order().paidAt()).isNull();
    assertThat(body.order().productName()).isEqualTo("아기 블록 기본 세트");
    assertThat(body.order().address().recipientName()).isEqualTo("김예시");
    assertThat(body.order().address().phone()).isEqualTo("01012345678");
    assertThat(body.order().productSnapshot().path("seller").path("display_name").asString(""))
        .isEqualTo("꼬물 장난감 상점");
    assertThat(
            body.order().productSnapshot().path("gallery").path(0).path("mime_type").asString(""))
        .isEqualTo("image/jpeg");
    assertThat(
            body.order().productSnapshot().path("gallery").path(0).path("content_url").asString(""))
        .isEqualTo("/api/v1/files/501/content");
    assertThat(body.order().productSnapshot().path("gallery").path(0).path("byte_size").asLong())
        .isEqualTo(184_320L);
    assertThat(
            body.order().productSnapshot().path("gallery").path(0).path("created_at").asString(""))
        .isEqualTo("2026-12-14T01:00:00.000000Z");
    assertThat(body.order().productSnapshot().path("notice_fields")).hasSize(2);

    ArgumentCaptor<NewOrder> captor = ArgumentCaptor.forClass(NewOrder.class);
    verify(orderMapper).insertOrder(captor.capture());
    NewOrder saved = captor.getValue();
    assertThat(saved.getRecipientNameEnc()).startsWith("v1:");
    assertThat(saved.getPhoneEnc()).startsWith("v1:");
    assertThat(saved.getRoadAddressEnc()).startsWith("v1:");
    assertThat(saved.getDetailAddressEnc()).startsWith("v1:");
    assertThat(saved.getDeliveryRequestEnc()).startsWith("v1:");
    assertThat(saved.getExpiresAt()).isEqualTo(RSV_EXPIRES);

    verify(orderMapper, never()).moveSaleHeldToSold(anyLong(), anyInt());
    verify(orderMapper, never()).moveMemberHeldToPaid(anyLong(), anyLong(), anyInt());
  }

  @Test
  void confirmsZeroTotalOrderInternallyWithNoChargeAndMovesHeldToSoldOnce() {
    stubValidConversionFixtures(0L, 0L, 1);

    CreateOrderRequest request =
        new CreateOrderRequest(
            ORDER_UUID,
            "901",
            "801",
            1,
            new OrderAddressRequest("김예시", "01012345678", "06236", "서울특별시 강남구 테헤란로 100", "", null),
            true);

    OrderResult result = orderService.createOrder(7L, request);

    assertThat(result.created()).isTrue();
    assertThat(result.response().result()).isEqualTo("CONFIRMED");
    assertThat(result.response().order().totalAmount()).isZero();
    assertThat(result.response().order().status()).isEqualTo("PAID");
    assertThat(result.response().order().paymentStatus()).isEqualTo("SUCCEEDED");
    assertThat(result.response().order().allocationState()).isEqualTo("SOLD");
    assertThat(result.response().order().paidAt()).isEqualTo("2026-12-14T01:05:00.000000Z");
    assertThat(result.response().order().address().detailAddress()).isNull();

    verify(orderMapper).moveSaleHeldToSold(801L, 1);
    verify(orderMapper).moveMemberHeldToPaid(801L, 7L, 1);
  }

  @Test
  void routesZeroPriceWithPositiveDeliveryFeeToRegularPaymentPending() {
    stubValidConversionFixtures(0L, 3_000L, 2);

    CreateOrderRequest request =
        new CreateOrderRequest(
            ORDER_UUID,
            "901",
            "801",
            2,
            new OrderAddressRequest(
                "김예시", "01012345678", "06236", "서울특별시 강남구 테헤란로 100", null, null),
            true);

    OrderResult result = orderService.createOrder(7L, request);

    assertThat(result.created()).isTrue();
    assertThat(result.response().result()).isEqualTo("READY");
    assertThat(result.response().order().totalAmount()).isEqualTo(3_000L);
    assertThat(result.response().order().status()).isEqualTo("PAYMENT_PENDING");
    assertThat(result.response().order().paymentStatus()).isEqualTo("READY");
    assertThat(result.response().order().allocationState()).isEqualTo("HELD");
    verify(orderMapper, never()).moveSaleHeldToSold(anyLong(), anyInt());
    verify(orderMapper, never()).moveMemberHeldToPaid(anyLong(), anyLong(), anyInt());
  }

  @Test
  void returnsExistingOrderOnIdempotentReplayAndRejectsDifferentInput() {
    OrderRecord existing =
        new OrderRecord(
            5001L,
            901L,
            "TEST-20261214-000901",
            801L,
            7L,
            ORDER_UUID,
            24_000L,
            1,
            3_000L,
            27_000L,
            "{\"name\":\"아기 블록 기본 세트\"}",
            "출고 안내",
            OrderStatus.EXPIRED,
            OrderAllocationState.RELEASED,
            RSV_EXPIRES,
            null,
            null,
            PaymentProvider.TOSS_TEST,
            null,
            PaymentStatus.FAILED,
            null,
            piiCipher.encrypt("김예시"),
            piiCipher.encrypt("01012345678"),
            "06236",
            piiCipher.encrypt("서울특별시 강남구 테헤란로 100"),
            null,
            null,
            RSV_CREATED.plusMinutes(1),
            RSV_EXPIRES);

    when(orderMapper.findByBuyerIdAndClientRequestId(7L, ORDER_UUID))
        .thenReturn(Optional.of(existing));
    when(orderMapper.findLatestPaymentOperation(5001L)).thenReturn(Optional.empty());

    // Equivalent normalized input (hyphen phone, blank detail_address) returns current EXPIRED
    // order
    CreateOrderRequest replay =
        new CreateOrderRequest(
            ORDER_UUID.toUpperCase(),
            "901",
            "801",
            1,
            new OrderAddressRequest(
                " 김예시 ", "010-1234-5678", "06236", "서울특별시 강남구 테헤란로 100", "   ", null),
            true);

    OrderResult result = orderService.createOrder(7L, replay);
    assertThat(result.created()).isFalse();
    assertThat(result.response().result()).isEqualTo("EXPIRED");
    assertThat(result.response().order().status()).isEqualTo("EXPIRED");

    // Different recipient name -> 409 IDEMPOTENCY_CONFLICT
    CreateOrderRequest different =
        new CreateOrderRequest(
            ORDER_UUID,
            "901",
            "801",
            1,
            new OrderAddressRequest(
                "박다른", "01012345678", "06236", "서울특별시 강남구 테헤란로 100", null, null),
            true);
    assertThatThrownBy(() -> orderService.createOrder(7L, different))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.IDEMPOTENCY_CONFLICT);
  }

  @Test
  void rejectsOtherOwnerExpiredConsumedMismatchedAndSameReservationUuid() {
    OrderAddressRequest addr =
        new OrderAddressRequest("김예시", "01012345678", "06236", "서울특별시 강남구 테헤란로 100", null, null);

    // Other member's reservation -> 404 RESOURCE_NOT_FOUND
    when(orderMapper.findByBuyerIdAndClientRequestId(7L, ORDER_UUID)).thenReturn(Optional.empty());
    when(orderMapper.findReservationLookupById(901L))
        .thenReturn(Optional.of(new OrderReservationLookup(901L, 999L, 801L, 1)));
    assertThatThrownBy(() ->
            orderService.createOrder(
                7L, new CreateOrderRequest(ORDER_UUID, "901", "801", 1, addr, true)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND);

    // Prepare locked fixtures for buyer 7
    when(orderMapper.findReservationLookupById(901L))
        .thenReturn(Optional.of(new OrderReservationLookup(901L, 7L, 801L, 1)));
    when(orderMapper.lockSaleById(801L))
        .thenReturn(
            Optional.of(
                new OrderSaleLockTarget(801L, 20L, 301L, 10L, 10_000L, 3_000L, "출고안내", 1, 0)));
    when(orderMapper.lockSaleMemberUsage(801L, 7L))
        .thenReturn(Optional.of(new SaleMemberUsage(801L, 7L, 1, 0)));

    // Same UUID as reservation -> 400 INVALID_INPUT
    when(orderMapper.findByBuyerIdAndClientRequestId(7L, RSV_UUID)).thenReturn(Optional.empty());
    when(orderMapper.lockReservationById(901L))
        .thenReturn(
            Optional.of(
                new OrderReservation(
                    901L,
                    7L,
                    801L,
                    1,
                    RSV_UUID,
                    OrderReservationState.HELD,
                    RSV_EXPIRES,
                    null,
                    null,
                    RSV_CREATED,
                    RSV_CREATED)));
    assertThatThrownBy(() ->
            orderService.createOrder(
                7L, new CreateOrderRequest(RSV_UUID, "901", "801", 1, addr, true)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.INVALID_INPUT);

    // Already CONSUMED -> 409 RESERVATION_NOT_AVAILABLE
    when(orderMapper.lockReservationById(901L))
        .thenReturn(
            Optional.of(
                new OrderReservation(
                    901L,
                    7L,
                    801L,
                    1,
                    RSV_UUID,
                    OrderReservationState.CONSUMED,
                    RSV_EXPIRES,
                    RSV_CREATED.plusMinutes(1),
                    null,
                    RSV_CREATED,
                    RSV_CREATED.plusMinutes(1))));
    assertThatThrownBy(() ->
            orderService.createOrder(
                7L, new CreateOrderRequest(ORDER_UUID, "901", "801", 1, addr, true)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(OrderErrorCode.RESERVATION_NOT_AVAILABLE);

    // Expired (expiresAt == now) -> 409 RESERVATION_EXPIRED
    LocalDateTime exactNow = LocalDateTime.ofInstant(FIXED_NOW, ZoneOffset.UTC);
    when(orderMapper.lockReservationById(901L))
        .thenReturn(
            Optional.of(
                new OrderReservation(
                    901L,
                    7L,
                    801L,
                    1,
                    RSV_UUID,
                    OrderReservationState.HELD,
                    exactNow,
                    null,
                    null,
                    exactNow.minusMinutes(30),
                    exactNow.minusMinutes(30))));
    assertThatThrownBy(() ->
            orderService.createOrder(
                7L, new CreateOrderRequest(ORDER_UUID, "901", "801", 1, addr, true)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(OrderErrorCode.RESERVATION_EXPIRED);

    // Quantity mismatch -> 409 RESERVATION_MISMATCH
    when(orderMapper.lockReservationById(901L))
        .thenReturn(
            Optional.of(
                new OrderReservation(
                    901L,
                    7L,
                    801L,
                    1,
                    RSV_UUID,
                    OrderReservationState.HELD,
                    RSV_EXPIRES,
                    null,
                    null,
                    RSV_CREATED,
                    RSV_CREATED)));
    assertThatThrownBy(() ->
            orderService.createOrder(
                7L, new CreateOrderRequest(ORDER_UUID, "901", "801", 2, addr, true)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(OrderErrorCode.RESERVATION_MISMATCH);

    // Server total > 10,000,000 -> 422 PAYMENT_AMOUNT_MISMATCH
    when(orderMapper.lockSaleById(801L))
        .thenReturn(
            Optional.of(
                new OrderSaleLockTarget(801L, 20L, 301L, 10L, 6_000_000L, 3_000L, "출고안내", 2, 0)));
    when(orderMapper.lockReservationById(901L))
        .thenReturn(
            Optional.of(
                new OrderReservation(
                    901L,
                    7L,
                    801L,
                    2,
                    RSV_UUID,
                    OrderReservationState.HELD,
                    RSV_EXPIRES,
                    null,
                    null,
                    RSV_CREATED,
                    RSV_CREATED)));
    assertThatThrownBy(() ->
            orderService.createOrder(
                7L, new CreateOrderRequest(ORDER_UUID, "901", "801", 2, addr, true)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(OrderErrorCode.PAYMENT_AMOUNT_MISMATCH);
  }

  @Test
  void getsOrderByClientRequestIdAndHidesOtherMembersOrders() {
    OrderRecord order =
        new OrderRecord(
            5001L,
            901L,
            "TEST-20261214-000901",
            801L,
            7L,
            ORDER_UUID,
            24_000L,
            1,
            3_000L,
            27_000L,
            "{\"name\":\"아기 블록 기본 세트\"}",
            "출고 안내",
            OrderStatus.PAYMENT_PENDING,
            OrderAllocationState.HELD,
            RSV_EXPIRES,
            null,
            null,
            PaymentProvider.TOSS_TEST,
            null,
            PaymentStatus.APPROVAL_UNKNOWN,
            null,
            piiCipher.encrypt("김예시"),
            piiCipher.encrypt("01012345678"),
            "06236",
            piiCipher.encrypt("서울특별시 강남구 테헤란로 100"),
            null,
            null,
            RSV_CREATED,
            RSV_CREATED);

    when(orderMapper.findByBuyerIdAndClientRequestId(7L, ORDER_UUID))
        .thenReturn(Optional.of(order));
    when(orderMapper.findLatestPaymentOperation(5001L))
        .thenReturn(
            Optional.of(
                new OrderPaymentOperationSummary(
                    1601L, "APPROVE", "BUYER", "UNKNOWN", RSV_CREATED, RSV_CREATED)));

    OrderResultResponse response = orderService.getOrderByClientRequestId(7L, ORDER_UUID);
    assertThat(response.result()).isEqualTo("CHECK_REQUIRED");
    assertThat(response.nextCheckAfterSeconds()).isEqualTo(5);
    assertThat(response.order().latestOperation()).isNotNull();
    assertThat(response.order().latestOperation().id()).isEqualTo("1601");

    when(orderMapper.findByBuyerIdAndClientRequestId(8L, ORDER_UUID)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> orderService.getOrderByClientRequestId(8L, ORDER_UUID))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.ORDER_REQUEST_NOT_FOUND);
  }

  private void stubValidConversionFixtures(long unitPrice, long deliveryFee, int quantity) {
    when(orderMapper.findByBuyerIdAndClientRequestId(7L, ORDER_UUID)).thenReturn(Optional.empty());
    when(orderMapper.findReservationLookupById(901L))
        .thenReturn(Optional.of(new OrderReservationLookup(901L, 7L, 801L, quantity)));
    when(orderMapper.lockSaleById(801L))
        .thenReturn(
            Optional.of(
                new OrderSaleLockTarget(
                    801L,
                    20L,
                    301L,
                    10L,
                    unitPrice,
                    deliveryFee,
                    "결제 완료 후 2영업일 이내 출고합니다.",
                    quantity,
                    0)));
    when(orderMapper.lockSaleMemberUsage(801L, 7L))
        .thenReturn(Optional.of(new SaleMemberUsage(801L, 7L, quantity, 0)));
    when(orderMapper.lockReservationById(901L))
        .thenReturn(
            Optional.of(
                new OrderReservation(
                    901L,
                    7L,
                    801L,
                    quantity,
                    RSV_UUID,
                    OrderReservationState.HELD,
                    RSV_EXPIRES,
                    null,
                    null,
                    RSV_CREATED,
                    RSV_CREATED)));
    when(orderMapper.findProductSnapshotSource(301L))
        .thenReturn(
            Optional.of(
                new OrderProductSnapshotSource(
                    301L,
                    10L,
                    "아기 블록 기본 세트",
                    "BB-001",
                    null,
                    null,
                    "꼬물토이",
                    "꼬물제조",
                    LocalDate.of(2026, 10, 1),
                    "MONTH",
                    "{\"material\":\"합성수지\",\"recommended_age\":\"36개월 이상\"}",
                    "{\"country_of_origin\":\"대한민국\"}",
                    "품질보증안내",
                    "{\"type\":\"doc\",\"content\":[]}",
                    "SAFETY_CONFIRMATION",
                    "CB061R123-4567",
                    20L,
                    "꼬물 장난감 상점",
                    "아이의 즐거운 놀이를 위한 장난감 상점입니다.",
                    "0212345678",
                    "https://example.com/store/20")));
    when(orderMapper.findProductGalleryImages(301L))
        .thenReturn(
            List.of(
                new OrderProductImageRow(
                    501L, "PRODUCT_GALLERY", "image/jpeg", 184_320L, RSV_CREATED)));
    when(categoryPolicyMapper.findNoticeFieldsByCategoryId(10L))
        .thenReturn(
            List.of(
                new CategoryNoticeField(
                    1L,
                    10L,
                    "TOY",
                    "material",
                    "재질",
                    FieldValueType.TEXT,
                    true,
                    "attribute_values.material",
                    "{}",
                    0),
                new CategoryNoticeField(
                    2L,
                    10L,
                    "TOY",
                    "country_of_origin",
                    "제조국",
                    FieldValueType.TEXT,
                    true,
                    null,
                    "{}",
                    1)));
    when(orderMapper.consumeReservation(eq(901L), any(LocalDateTime.class))).thenReturn(1);
    lenient().when(orderMapper.moveSaleHeldToSold(801L, quantity)).thenReturn(1);
    lenient().when(orderMapper.moveMemberHeldToPaid(801L, 7L, quantity)).thenReturn(1);
    when(orderMapper.insertOrder(any(NewOrder.class)))
        .thenAnswer(inv -> {
          NewOrder newOrder = inv.getArgument(0);
          newOrder.setId(5001L);
          return 1;
        });
  }
}
