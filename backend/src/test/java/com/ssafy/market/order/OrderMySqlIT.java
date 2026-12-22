package com.ssafy.market.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.order.dto.request.CreateOrderRequest;
import com.ssafy.market.order.dto.request.CreateOrderReservationRequest;
import com.ssafy.market.order.dto.request.OrderAddressRequest;
import com.ssafy.market.order.dto.response.OrderDetailResponse;
import com.ssafy.market.order.dto.response.OrderListResponse;
import com.ssafy.market.order.dto.response.OrderResultResponse;
import com.ssafy.market.order.error.OrderErrorCode;
import com.ssafy.market.order.service.OrderReservationResult;
import com.ssafy.market.order.service.OrderReservationService;
import com.ssafy.market.order.service.OrderResult;
import com.ssafy.market.order.service.OrderService;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.test.context.ActiveProfiles;

/**
 * Explicit opt-in real MySQL 8.4 integration and concurrency verification for ORDER-01 / ORDER-02.
 *
 * <p>Run with: {@code ./mvnw -Dtest=OrderMySqlIT test}
 */
@SpringBootTest(
    properties = {
      "app.security.pii.require-key-on-startup=true",
      "app.security.pii.encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
      "app.security.jwt.signing-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="
    })
@ActiveProfiles("db")
class OrderMySqlIT {

  @Autowired private OrderReservationService orderReservationService;
  @Autowired private OrderService orderService;
  @Autowired private JdbcTemplate jdbcTemplate;

  private final List<Long> createdCategoryIds = new ArrayList<>();
  private final List<Long> createdMemberIds = new ArrayList<>();
  private final List<Long> createdProductIds = new ArrayList<>();
  private final List<Long> createdSaleIds = new ArrayList<>();

  private long leafCategoryId;
  private long sellerId;
  private long buyerAId;
  private long buyerBId;

  @BeforeEach
  void setUpBaseFixtures() {
    String tag = UUID.randomUUID().toString().substring(0, 8);
    long parentCategoryId = insertCategory(null, "ORD_IT_P_" + tag, "주문IT대분류");
    leafCategoryId = insertCategory(parentCategoryId, "ORD_IT_L_" + tag, "주문IT품목");
    jdbcTemplate.update(
        """
        INSERT INTO category_certification_types (
          category_id, certification_type, number_required, lookup_supported,
          allow_cert_empty, allow_unsupported, match_required, guidance
        ) VALUES (?, 'SAFETY_CONFIRMATION', 1, 1, 0, 0, 1, 'IT 안내')
        """,
        leafCategoryId);

    sellerId = insertMember("ord-seller-" + tag, "SELLER");
    jdbcTemplate.update(
        """
        INSERT INTO seller_profiles (
          member_id, legal_name, birth_date_enc, postal_code, road_address_enc,
          detail_address_enc, display_name, store_url, introduction, customer_phone
        ) VALUES (?, '테스트판매자', NULL, '06236', 'enc-road', NULL, '테스트스토어', NULL, '소개글', '01012345678')
        """,
        sellerId);
    buyerAId = insertMember("ord-buyerA-" + tag, "MEMBER");
    buyerBId = insertMember("ord-buyerB-" + tag, "MEMBER");
  }

  @AfterEach
  void tearDownFixtures() {
    for (Long saleId : createdSaleIds) {
      jdbcTemplate.update(
          "DELETE po FROM payment_operations po INNER JOIN orders o ON o.id = po.order_id WHERE o.sale_id = ?",
          saleId);
      jdbcTemplate.update("DELETE FROM orders WHERE sale_id = ?", saleId);
      jdbcTemplate.update("DELETE FROM order_reservations WHERE sale_id = ?", saleId);
      jdbcTemplate.update("DELETE FROM sale_member_usage WHERE sale_id = ?", saleId);
      jdbcTemplate.update("DELETE FROM sales WHERE id = ?", saleId);
    }
    for (Long productId : createdProductIds) {
      jdbcTemplate.update("DELETE FROM product_checks WHERE product_id = ?", productId);
      jdbcTemplate.update("DELETE FROM products WHERE id = ?", productId);
    }
    for (Long memberId : createdMemberIds) {
      jdbcTemplate.update("DELETE FROM seller_profiles WHERE member_id = ?", memberId);
      jdbcTemplate.update("DELETE FROM member_roles WHERE member_id = ?", memberId);
      jdbcTemplate.update("DELETE FROM members WHERE id = ?", memberId);
    }
    if (leafCategoryId > 0) {
      jdbcTemplate.update(
          "DELETE FROM category_certification_types WHERE category_id = ?", leafCategoryId);
    }
    for (int i = createdCategoryIds.size() - 1; i >= 0; i--) {
      jdbcTemplate.update("DELETE FROM categories WHERE id = ?", createdCategoryIds.get(i));
    }
    createdSaleIds.clear();
    createdProductIds.clear();
    createdMemberIds.clear();
    createdCategoryIds.clear();
  }

  @Test
  void convertsReservationWithoutDoubleCountingAndRecoversByUuidOnRealMySql() {
    long productId = insertValidProduct();
    LocalDateTime now =
        LocalDateTime.ofInstant(Instant.now().truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
    long saleId =
        insertSale(productId, 10_000L, 3_000L, 5, 3, now.minusMinutes(10), now.plusHours(1));

    OrderReservationResult reserved =
        orderReservationService.createReservation(
            buyerAId,
            new CreateOrderReservationRequest(
                UUID.randomUUID().toString(), String.valueOf(saleId), 2));
    long rsvId = reserved.reservation().id();
    String orderUuid = UUID.randomUUID().toString();

    OrderResult created =
        orderService.createOrder(
            buyerAId,
            new CreateOrderRequest(
                orderUuid,
                String.valueOf(rsvId),
                String.valueOf(saleId),
                2,
                sampleAddress(),
                true));

    assertThat(created.created()).isTrue();
    assertThat(created.response().result()).isEqualTo("READY");
    assertThat(created.response().order().totalAmount()).isEqualTo(23_000L);
    assertThat(created.response().order().status()).isEqualTo("PAYMENT_PENDING");
    assertThat(created.response().order().paymentStatus()).isEqualTo("READY");
    assertThat(created.response().order().allocationState()).isEqualTo("HELD");

    String rsvState =
        jdbcTemplate.queryForObject(
            "SELECT state FROM order_reservations WHERE id = ?", String.class, rsvId);
    assertThat(rsvState).isEqualTo("CONSUMED");

    Integer saleHeld =
        jdbcTemplate.queryForObject(
            "SELECT held_quantity FROM sales WHERE id = ?", Integer.class, saleId);
    Integer memberHeld =
        jdbcTemplate.queryForObject(
            "SELECT held_quantity FROM sale_member_usage WHERE sale_id = ? AND member_id = ?",
            Integer.class,
            saleId,
            buyerAId);
    assertThat(saleHeld).isEqualTo(2);
    assertThat(memberHeld).isEqualTo(2);

    String encryptedRecipient =
        jdbcTemplate.queryForObject(
            "SELECT recipient_name_enc FROM orders WHERE reservation_id = ?", String.class, rsvId);
    assertThat(encryptedRecipient).startsWith("v1:");

    // ORDER-02 recovery by buyerA succeeds, buyerB gets 404 ORDER_REQUEST_NOT_FOUND
    OrderResultResponse recovered = orderService.getOrderByClientRequestId(buyerAId, orderUuid);
    assertThat(recovered.order().id()).isEqualTo(created.response().order().id());
    assertThat(recovered.order().address().recipientName()).isEqualTo("김예시");

    assertThatThrownBy(() -> orderService.getOrderByClientRequestId(buyerBId, orderUuid))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.ORDER_REQUEST_NOT_FOUND);
  }

  @Test
  void confirmsZeroTotalWithNoChargeAndRoutesZeroPriceWithDeliveryFeeToTossTest() {
    LocalDateTime now =
        LocalDateTime.ofInstant(Instant.now().truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);

    // 0 won product + 0 won delivery -> NO_CHARGE PAID/SUCCEEDED/SOLD
    long zeroProduct = insertValidProduct();
    long zeroSale = insertSale(zeroProduct, 0L, 0L, 5, 2, now.minusMinutes(10), now.plusHours(1));
    OrderReservationResult zeroRsv =
        orderReservationService.createReservation(
            buyerAId,
            new CreateOrderReservationRequest(
                UUID.randomUUID().toString(), String.valueOf(zeroSale), 2));

    OrderResult zeroOrder =
        orderService.createOrder(
            buyerAId,
            new CreateOrderRequest(
                UUID.randomUUID().toString(),
                String.valueOf(zeroRsv.reservation().id()),
                String.valueOf(zeroSale),
                2,
                sampleAddress(),
                true));

    assertThat(zeroOrder.created()).isTrue();
    assertThat(zeroOrder.response().result()).isEqualTo("CONFIRMED");
    assertThat(zeroOrder.response().order().status()).isEqualTo("PAID");
    assertThat(zeroOrder.response().order().allocationState()).isEqualTo("SOLD");

    Integer zeroSaleHeld =
        jdbcTemplate.queryForObject(
            "SELECT held_quantity FROM sales WHERE id = ?", Integer.class, zeroSale);
    Integer zeroSaleSold =
        jdbcTemplate.queryForObject(
            "SELECT sold_quantity FROM sales WHERE id = ?", Integer.class, zeroSale);
    Integer zeroMemberHeld =
        jdbcTemplate.queryForObject(
            "SELECT held_quantity FROM sale_member_usage WHERE sale_id = ? AND member_id = ?",
            Integer.class,
            zeroSale,
            buyerAId);
    Integer zeroMemberPaid =
        jdbcTemplate.queryForObject(
            "SELECT paid_quantity FROM sale_member_usage WHERE sale_id = ? AND member_id = ?",
            Integer.class,
            zeroSale,
            buyerAId);
    assertThat(zeroSaleHeld).isZero();
    assertThat(zeroSaleSold).isEqualTo(2);
    assertThat(zeroMemberHeld).isZero();
    assertThat(zeroMemberPaid).isEqualTo(2);

    // 0 won product + 3000 won delivery -> TOSS_TEST PAYMENT_PENDING/READY/HELD
    long deliveryProduct = insertValidProduct();
    long deliverySale =
        insertSale(deliveryProduct, 0L, 3_000L, 5, 2, now.minusMinutes(10), now.plusHours(1));
    OrderReservationResult deliveryRsv =
        orderReservationService.createReservation(
            buyerAId,
            new CreateOrderReservationRequest(
                UUID.randomUUID().toString(), String.valueOf(deliverySale), 1));
    OrderResult deliveryOrder =
        orderService.createOrder(
            buyerAId,
            new CreateOrderRequest(
                UUID.randomUUID().toString(),
                String.valueOf(deliveryRsv.reservation().id()),
                String.valueOf(deliverySale),
                1,
                sampleAddress(),
                true));
    assertThat(deliveryOrder.response().result()).isEqualTo("READY");
    assertThat(deliveryOrder.response().order().totalAmount()).isEqualTo(3_000L);
    assertThat(deliveryOrder.response().order().status()).isEqualTo("PAYMENT_PENDING");
    assertThat(deliveryOrder.response().order().allocationState()).isEqualTo("HELD");
  }

  @Test
  void concurrentConversionAllowsOnlyOneOrderPerReservationAndConvergesSameUuid() throws Exception {
    LocalDateTime now =
        LocalDateTime.ofInstant(Instant.now().truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
    long productId = insertValidProduct();
    long saleId =
        insertSale(productId, 10_000L, 3_000L, 5, 5, now.minusMinutes(10), now.plusHours(1));

    // Case 1: two different order UUIDs racing on the same reservation_id
    OrderReservationResult rsv1 =
        orderReservationService.createReservation(
            buyerAId,
            new CreateOrderReservationRequest(
                UUID.randomUUID().toString(), String.valueOf(saleId), 1));
    ExecutorService pool1 = Executors.newFixedThreadPool(2);
    CountDownLatch ready1 = new CountDownLatch(2);
    CountDownLatch start1 = new CountDownLatch(1);
    try {
      List<Future<Object>> futures = new ArrayList<>();
      for (int i = 0; i < 2; i++) {
        futures.add(
            pool1.submit(() -> {
              ready1.countDown();
              start1.await();
              try {
                return orderService.createOrder(
                    buyerAId,
                    new CreateOrderRequest(
                        UUID.randomUUID().toString(),
                        String.valueOf(rsv1.reservation().id()),
                        String.valueOf(saleId),
                        1,
                        sampleAddress(),
                        true));
              } catch (ApiException ex) {
                return ex;
              }
            }));
      }
      ready1.await();
      start1.countDown();
      List<Object> outcomes = List.of(futures.get(0).get(), futures.get(1).get());
      long createdCount =
          outcomes.stream().filter(o -> o instanceof OrderResult r && r.created()).count();
      long conflictCount =
          outcomes.stream()
              .filter(o ->
                  o instanceof ApiException ex
                      && ex.errorCode() == OrderErrorCode.RESERVATION_NOT_AVAILABLE)
              .count();
      assertThat(createdCount).isEqualTo(1);
      assertThat(conflictCount).isEqualTo(1);
    } finally {
      pool1.shutdownNow();
    }

    // Case 2: 4 concurrent requests with the same order UUID converge to 1 created + 3 replays
    OrderReservationResult rsv2 =
        orderReservationService.createReservation(
            buyerAId,
            new CreateOrderReservationRequest(
                UUID.randomUUID().toString(), String.valueOf(saleId), 1));
    String sharedOrderUuid = UUID.randomUUID().toString();
    ExecutorService pool2 = Executors.newFixedThreadPool(4);
    CountDownLatch ready2 = new CountDownLatch(4);
    CountDownLatch start2 = new CountDownLatch(1);
    try {
      List<Future<OrderResult>> futures = new ArrayList<>();
      for (int i = 0; i < 4; i++) {
        futures.add(
            pool2.submit(() -> {
              ready2.countDown();
              start2.await();
              return orderService.createOrder(
                  buyerAId,
                  new CreateOrderRequest(
                      sharedOrderUuid,
                      String.valueOf(rsv2.reservation().id()),
                      String.valueOf(saleId),
                      1,
                      sampleAddress(),
                      true));
            }));
      }
      ready2.await();
      start2.countDown();
      List<OrderResult> results = new ArrayList<>();
      for (Future<OrderResult> f : futures) {
        results.add(f.get());
      }
      Set<String> ids =
          results.stream().map(r -> r.response().order().id()).collect(Collectors.toSet());
      long createdCount = results.stream().filter(OrderResult::created).count();
      assertThat(ids).hasSize(1);
      assertThat(createdCount).isEqualTo(1);
    } finally {
      pool2.shutdownNow();
    }
  }

  @Test
  void listsAndInspectsOwnOrdersWithCountsSnapshotImmutabilityAndActiveCancelBoundaryOnRealMySql() {
    LocalDateTime now =
        LocalDateTime.ofInstant(Instant.now().truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);

    long paidProductId = insertValidProduct();
    long paidSaleId =
        insertSale(paidProductId, 0L, 0L, 5, 5, now.minusMinutes(10), now.plusHours(1));
    long pendingProductId = insertValidProduct();
    long pendingSaleId =
        insertSale(pendingProductId, 12_000L, 3_000L, 5, 5, now.minusMinutes(10), now.plusHours(1));

    // Buyer A order 1: 0 won -> PAID/SUCCEEDED/SOLD
    OrderReservationResult rsv1 =
        orderReservationService.createReservation(
            buyerAId,
            new CreateOrderReservationRequest(
                UUID.randomUUID().toString(), String.valueOf(paidSaleId), 1));
    OrderResult paidOrder =
        orderService.createOrder(
            buyerAId,
            new CreateOrderRequest(
                UUID.randomUUID().toString(),
                String.valueOf(rsv1.reservation().id()),
                String.valueOf(paidSaleId),
                1,
                sampleAddress(),
                true));

    // Buyer A order 2: 15000 won -> PAYMENT_PENDING/READY/HELD
    OrderReservationResult rsv2 =
        orderReservationService.createReservation(
            buyerAId,
            new CreateOrderReservationRequest(
                UUID.randomUUID().toString(), String.valueOf(pendingSaleId), 1));
    OrderResult pendingOrder =
        orderService.createOrder(
            buyerAId,
            new CreateOrderRequest(
                UUID.randomUUID().toString(),
                String.valueOf(rsv2.reservation().id()),
                String.valueOf(pendingSaleId),
                1,
                sampleAddress(),
                true));

    // Buyer B order (must not appear in Buyer A's list or counts)
    OrderReservationResult rsvB =
        orderReservationService.createReservation(
            buyerBId,
            new CreateOrderReservationRequest(
                UUID.randomUUID().toString(), String.valueOf(pendingSaleId), 1));
    orderService.createOrder(
        buyerBId,
        new CreateOrderRequest(
            UUID.randomUUID().toString(),
            String.valueOf(rsvB.reservation().id()),
            String.valueOf(pendingSaleId),
            1,
            sampleAddress(),
            true));

    // Mutate product name and sale price/dispatch_notice AFTER order creation
    jdbcTemplate.update("UPDATE products SET name = '변경된상품명' WHERE id = ?", pendingProductId);
    jdbcTemplate.update(
        "UPDATE sales SET unit_price = 99000, dispatch_notice = '변경된출고안내' WHERE id = ?",
        pendingSaleId);

    // ORDER-03: filter by status=PAID -> items has 1 PAID order, counts still includes both
    OrderListResponse filtered = orderService.getMyOrders(buyerAId, "PAID", null, null, 1, 20);
    assertThat(filtered.items()).hasSize(1);
    assertThat(filtered.items().get(0).id()).isEqualTo(paidOrder.response().order().id());
    assertThat(filtered.items().get(0).productName()).isEqualTo("테스트유모차");
    assertThat(filtered.counts().all()).isEqualTo(2L);
    assertThat(filtered.counts().paid()).isEqualTo(1L);
    assertThat(filtered.counts().paymentPending()).isEqualTo(1L);

    // ORDER-04: pending order preserves snapshot & dispatch_notice & unit_price, can_pay=true
    OrderDetailResponse pendingDetail =
        orderService.getMyOrderDetail(buyerAId, pendingOrder.response().order().id());
    assertThat(pendingDetail.productName()).isEqualTo("테스트유모차");
    assertThat(pendingDetail.productSnapshot().path("name").asString()).isEqualTo("테스트유모차");
    assertThat(pendingDetail.unitPrice()).isEqualTo(12_000L);
    assertThat(pendingDetail.dispatchNotice()).isEqualTo("출고안내");
    assertThat(pendingDetail.address().recipientName()).isEqualTo("김예시");
    assertThat(pendingDetail.canPay()).isTrue();
    assertThat(pendingDetail.canCancel()).isFalse();
    assertThat(pendingDetail.nextAction()).isEqualTo("PAY");

    // ORDER-04: paid order can_cancel=true before active cancel op
    long paidOrderId = Long.parseLong(paidOrder.response().order().id());
    OrderDetailResponse paidDetailBefore =
        orderService.getMyOrderDetail(buyerAId, String.valueOf(paidOrderId));
    assertThat(paidDetailBefore.canCancel()).isTrue();
    assertThat(paidDetailBefore.requiresResultCheck()).isFalse();

    // Insert active CANCEL operation -> can_cancel becomes false & requires_result_check=true
    jdbcTemplate.update(
        """
        INSERT INTO payment_operations (
          order_id, kind, origin, request_id, idempotency_key, status
        ) VALUES (?, 'CANCEL', 'BUYER', ?, ?, 'IN_FLIGHT')
        """,
        paidOrderId,
        UUID.randomUUID().toString(),
        "cancel-" + UUID.randomUUID());

    OrderDetailResponse paidDetailDuringCancel =
        orderService.getMyOrderDetail(buyerAId, String.valueOf(paidOrderId));
    assertThat(paidDetailDuringCancel.canCancel()).isFalse();
    assertThat(paidDetailDuringCancel.requiresResultCheck()).isTrue();
    assertThat(paidDetailDuringCancel.nextAction()).isEqualTo("CHECK_RESULT");
    assertThat(paidDetailDuringCancel.latestOperation()).isNotNull();
    assertThat(paidDetailDuringCancel.latestOperation().kind()).isEqualTo("CANCEL");
    assertThat(paidDetailDuringCancel.latestOperation().status()).isEqualTo("IN_FLIGHT");

    // Foreign buyer access -> 404 RESOURCE_NOT_FOUND
    assertThatThrownBy(() -> orderService.getMyOrderDetail(buyerBId, String.valueOf(paidOrderId)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND);
  }

  private static OrderAddressRequest sampleAddress() {
    return new OrderAddressRequest(
        "김예시", "010-1234-5678", "06236", "서울특별시 강남구 테헤란로 100", "101동 1001호", "문 앞에 놓아 주세요.");
  }

  private long insertCategory(Long parentId, String code, String name) {
    KeyHolder keyHolder = new GeneratedKeyHolder();
    jdbcTemplate.update(
        con -> {
          PreparedStatement ps =
              con.prepareStatement(
                  "INSERT INTO categories (parent_id, code, name, display_order) VALUES (?, ?, ?, 1)",
                  Statement.RETURN_GENERATED_KEYS);
          if (parentId == null) {
            ps.setNull(1, java.sql.Types.BIGINT);
          } else {
            ps.setLong(1, parentId);
          }
          ps.setString(2, code);
          ps.setString(3, name);
          return ps;
        },
        keyHolder);
    long id = keyHolder.getKey().longValue();
    createdCategoryIds.add(id);
    return id;
  }

  private long insertMember(String suffix, String role) {
    String digits = String.valueOf(Math.abs(suffix.hashCode()) % 100_000_000);
    String phone = "010" + "0".repeat(8 - digits.length()) + digits;
    String nickname = ("u" + suffix.replaceAll("[^a-zA-Z0-9]", "")).substring(0, 12);
    KeyHolder keyHolder = new GeneratedKeyHolder();
    jdbcTemplate.update(
        con -> {
          PreparedStatement ps =
              con.prepareStatement(
                  """
                  INSERT INTO members (naver_subject, name, email, phone, nickname, region)
                  VALUES (?, '테스트회원', ?, ?, ?, '역삼동')
                  """,
                  Statement.RETURN_GENERATED_KEYS);
          ps.setString(1, "sub-" + suffix);
          ps.setString(2, suffix + "@example.com");
          ps.setString(3, phone);
          ps.setString(4, nickname);
          return ps;
        },
        keyHolder);
    long id = keyHolder.getKey().longValue();
    createdMemberIds.add(id);
    jdbcTemplate.update("INSERT INTO member_roles (member_id, role_code) VALUES (?, ?)", id, role);
    return id;
  }

  private long insertValidProduct() {
    KeyHolder keyHolder = new GeneratedKeyHolder();
    jdbcTemplate.update(
        con -> {
          PreparedStatement ps =
              con.prepareStatement(
                  """
                  INSERT INTO products (
                    seller_id, category_id, name, quality_assurance, description_doc,
                    certification_type, certification_number
                  ) VALUES (?, ?, '테스트유모차', '품질보증안내', JSON_OBJECT('type', 'doc'),
                            'SAFETY_CONFIRMATION', 'CB061R123-4567')
                  """,
                  Statement.RETURN_GENERATED_KEYS);
          ps.setLong(1, sellerId);
          ps.setLong(2, leafCategoryId);
          return ps;
        },
        keyHolder);
    long productId = keyHolder.getKey().longValue();
    createdProductIds.add(productId);
    LocalDateTime checkedAt = LocalDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);
    jdbcTemplate.update(
        """
        INSERT INTO product_checks (
          product_id, check_kind, result_status, match_status, restriction_found, result_data, checked_at
        ) VALUES (?, 'CERTIFICATION', 'SUCCESS', 'MATCH', FALSE, JSON_OBJECT(), ?),
                 (?, 'RECALL', 'EMPTY', 'NOT_APPLICABLE', FALSE, JSON_OBJECT(), ?)
        """,
        productId,
        checkedAt,
        productId,
        checkedAt);
    return productId;
  }

  private long insertSale(
      long productId,
      long unitPrice,
      long deliveryFee,
      int supply,
      int perMemberLimit,
      LocalDateTime startsAt,
      LocalDateTime endsAt) {
    KeyHolder keyHolder = new GeneratedKeyHolder();
    jdbcTemplate.update(
        con -> {
          PreparedStatement ps =
              con.prepareStatement(
                  """
                  INSERT INTO sales (
                    seller_id, product_id, title, category_id, unit_price,
                    supply_quantity, per_member_limit, held_quantity, sold_quantity,
                    starts_at, ends_at, delivery_fee, dispatch_notice
                  ) VALUES (?, ?, '테스트판매글', ?, ?, ?, ?, 0, 0, ?, ?, ?, '출고안내')
                  """,
                  Statement.RETURN_GENERATED_KEYS);
          ps.setLong(1, sellerId);
          ps.setLong(2, productId);
          ps.setLong(3, leafCategoryId);
          ps.setLong(4, unitPrice);
          ps.setInt(5, supply);
          ps.setInt(6, perMemberLimit);
          ps.setObject(7, startsAt);
          ps.setObject(8, endsAt);
          ps.setLong(9, deliveryFee);
          return ps;
        },
        keyHolder);
    long saleId = keyHolder.getKey().longValue();
    createdSaleIds.add(saleId);
    return saleId;
  }
}
