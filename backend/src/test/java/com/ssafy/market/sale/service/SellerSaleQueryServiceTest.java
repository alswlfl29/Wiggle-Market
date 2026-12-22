package com.ssafy.market.sale.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.market.common.crypto.PiiCipher;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.masking.PiiViewMapper;
import com.ssafy.market.order.domain.OrderAllocationState;
import com.ssafy.market.order.domain.OrderPaymentOperationSummary;
import com.ssafy.market.order.domain.OrderStatus;
import com.ssafy.market.order.domain.OrderStatusCountRow;
import com.ssafy.market.order.domain.PaymentStatus;
import com.ssafy.market.order.service.OrderProductSnapshotBuilder;
import com.ssafy.market.question.domain.QuestionRecord;
import com.ssafy.market.question.dto.response.QuestionCounts;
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
import com.ssafy.market.sale.dto.response.SellerOrderDetailResponse;
import com.ssafy.market.sale.dto.response.SellerSaleListResponse;
import com.ssafy.market.sale.dto.response.SellerSaleOrderListResponse;
import com.ssafy.market.sale.dto.response.SellerSaleQuestionListResponse;
import com.ssafy.market.sale.dto.response.SellerSaleStatusCountsResponse;
import com.ssafy.market.sale.mapper.SellerSaleMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class SellerSaleQueryServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-14T01:00:00Z");

  @Mock private SellerSaleMapper sellerSaleMapper;

  private SellerSaleQueryService service;

  @BeforeEach
  void setUp() {
    PiiCipher passthroughCipher =
        new PiiCipher() {
          @Override
          public String encrypt(String plaintext) {
            return plaintext == null ? null : "enc:" + plaintext;
          }

          @Override
          public String decrypt(String ciphertext) {
            if (ciphertext == null) {
              return null;
            }
            return ciphertext.startsWith("enc:") ? ciphertext.substring(4) : ciphertext;
          }
        };
    PiiViewMapper piiViewMapper = new PiiViewMapper(passthroughCipher);
    OrderProductSnapshotBuilder snapshotBuilder =
        new OrderProductSnapshotBuilder(JsonMapper.builder().build(), piiViewMapper);
    service =
        new SellerSaleQueryService(
            sellerSaleMapper, snapshotBuilder, piiViewMapper, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void searchMySalesExcludesOwnDisplayStatusFromCountsAndKeepsQuestionFilterAndAggregates() {
    SaleSummaryRow sale1 = sampleSaleRow(801L, 20L, 30, 1, 1, false);
    SaleSummaryRow sale2 = sampleSaleRow(802L, 20L, 10, 5, 5, false);

    when(sellerSaleMapper.findSellerSales(any())).thenReturn(List.of(sale1, sale2));
    when(sellerSaleMapper.countSellerSalesByDisplayStatus(any()))
        .thenReturn(new SellerSaleStatusCountsResponse(3L, 1L, 1L, 1L, 0L, 0L));
    when(sellerSaleMapper.countOrdersBySaleIds(eq(20L), eq(List.of(801L, 802L))))
        .thenReturn(
            List.of(
                new SaleOrderStatusCountRow(801L, OrderStatus.PAYMENT_PENDING, 2L),
                new SaleOrderStatusCountRow(801L, OrderStatus.PAID, 3L)));
    when(sellerSaleMapper.countQuestionsBySaleIds(eq(20L), eq(List.of(801L, 802L))))
        .thenReturn(List.of(new SaleQuestionCountRow(801L, 4L, 1L, 3L)));

    SellerSaleListResponse response =
        service.searchMySales(
            20L,
            "블록_50%",
            "ON_SALE",
            "HAS_WAITING",
            "2026-12-14T00:00:00+09:00",
            "2026-12-15T00:00:00+09:00",
            1,
            20);

    ArgumentCaptor<SellerSaleListQuery> listCaptor =
        ArgumentCaptor.forClass(SellerSaleListQuery.class);
    verify(sellerSaleMapper).findSellerSales(listCaptor.capture());
    SellerSaleListQuery listQuery = listCaptor.getValue();
    assertThat(listQuery.sellerId()).isEqualTo(20L);
    assertThat(listQuery.keywordLike()).isEqualTo("%블록\\_50\\%%");
    assertThat(listQuery.displayStatus()).isEqualTo(SaleDisplayStatus.ON_SALE);
    assertThat(listQuery.questionFilter()).isEqualTo(SellerQuestionFilter.HAS_WAITING);
    assertThat(listQuery.fromUtc()).isEqualTo(LocalDateTime.of(2026, 12, 13, 15, 0));
    assertThat(listQuery.toUtc()).isEqualTo(LocalDateTime.of(2026, 12, 14, 15, 0));
    assertThat(listQuery.limitPlusOne()).isEqualTo(21);
    assertThat(listQuery.offset()).isEqualTo(0L);

    ArgumentCaptor<SellerSaleCountQuery> countCaptor =
        ArgumentCaptor.forClass(SellerSaleCountQuery.class);
    verify(sellerSaleMapper).countSellerSalesByDisplayStatus(countCaptor.capture());
    SellerSaleCountQuery countQuery = countCaptor.getValue();
    assertThat(countQuery.sellerId()).isEqualTo(20L);
    assertThat(countQuery.keywordLike()).isEqualTo("%블록\\_50\\%%");
    assertThat(countQuery.questionFilter()).isEqualTo(SellerQuestionFilter.HAS_WAITING);
    assertThat(countQuery.fromUtc()).isEqualTo(LocalDateTime.of(2026, 12, 13, 15, 0));
    assertThat(countQuery.toUtc()).isEqualTo(LocalDateTime.of(2026, 12, 14, 15, 0));

    assertThat(response.items()).hasSize(2);
    assertThat(response.items().get(0).id()).isEqualTo("801");
    assertThat(response.items().get(0).displayStatus()).isEqualTo("ON_SALE");
    assertThat(response.items().get(0).orderCounts().all()).isEqualTo(5L);
    assertThat(response.items().get(0).orderCounts().paymentPending()).isEqualTo(2L);
    assertThat(response.items().get(0).orderCounts().paid()).isEqualTo(3L);
    assertThat(response.items().get(0).questionCounts().all()).isEqualTo(4L);
    assertThat(response.items().get(0).questionCounts().waiting()).isEqualTo(1L);
    assertThat(response.items().get(0).questionCounts().answered()).isEqualTo(3L);

    // Sale 802 has no orders or questions -> zero counts rather than null
    assertThat(response.items().get(1).id()).isEqualTo("802");
    assertThat(response.items().get(1).displayStatus()).isEqualTo("SOLD_OUT");
    assertThat(response.items().get(1).orderCounts().all()).isEqualTo(0L);
    assertThat(response.items().get(1).questionCounts().all()).isEqualTo(0L);

    assertThat(response.counts().all()).isEqualTo(3L);
    assertThat(response.hasNext()).isFalse();
  }

  @Test
  void searchMySalesSkipsBatchCountsWhenPageIsEmptyAndSetsHasNextWhenExtraRowExists() {
    when(sellerSaleMapper.findSellerSales(any())).thenReturn(List.of());
    when(sellerSaleMapper.countSellerSalesByDisplayStatus(any()))
        .thenReturn(SellerSaleStatusCountsResponse.empty());

    SellerSaleListResponse emptyResponse =
        service.searchMySales(20L, null, null, null, null, null, 1, 20);

    assertThat(emptyResponse.items()).isEmpty();
    assertThat(emptyResponse.hasNext()).isFalse();
    verify(sellerSaleMapper, never()).countOrdersBySaleIds(eq(20L), any());
    verify(sellerSaleMapper, never()).countQuestionsBySaleIds(eq(20L), any());

    SaleSummaryRow sale1 = sampleSaleRow(801L, 20L, 10, 0, 0, false);
    SaleSummaryRow sale2 = sampleSaleRow(802L, 20L, 10, 0, 0, false);
    when(sellerSaleMapper.findSellerSales(any())).thenReturn(List.of(sale1, sale2));
    when(sellerSaleMapper.countOrdersBySaleIds(eq(20L), eq(List.of(801L)))).thenReturn(List.of());
    when(sellerSaleMapper.countQuestionsBySaleIds(eq(20L), eq(List.of(801L))))
        .thenReturn(List.of());

    SellerSaleListResponse pagedResponse =
        service.searchMySales(20L, null, null, "HAS_ANSWERED", null, null, 1, 1);

    assertThat(pagedResponse.items()).hasSize(1);
    assertThat(pagedResponse.hasNext()).isTrue();
  }

  @Test
  void searchMySalesRejectsInvalidFilters() {
    assertThatThrownBy(() ->
            service.searchMySales(
                20L,
                "a".repeat(101),
                "INVALID",
                "UNKNOWN",
                "2026-12-14T10:00:00Z",
                "2026-12-14T10:00:00Z",
                0,
                101))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields())
              .extracting(f -> f.field())
              .contains("q", "display_status", "question_filter", "to", "page", "size");
        });
  }

  @Test
  void getSaleOrdersMasksRecipientNameExcludesOwnStatusFromCountsAndKeepsSaleContextOnZeroRows() {
    SaleSummaryRow sale = sampleSaleRow(801L, 20L, 30, 1, 1, false);
    SellerOrderSummaryRow order =
        new SellerOrderSummaryRow(
            901L,
            "TEST-20261214-000901",
            801L,
            "아기 블록 기본 세트",
            2,
            24000L,
            3000L,
            51000L,
            OrderStatus.PAYMENT_PENDING,
            PaymentStatus.READY,
            OrderAllocationState.HELD,
            LocalDateTime.of(2026, 12, 14, 1, 0),
            LocalDateTime.of(2026, 12, 14, 1, 30),
            null,
            null,
            "enc:김예시");

    when(sellerSaleMapper.findSellerSaleSummaryById(20L, 801L)).thenReturn(Optional.of(sale));
    when(sellerSaleMapper.findSellerSaleOrders(any())).thenReturn(List.of(order));
    when(sellerSaleMapper.countSellerSaleOrdersByStatus(any()))
        .thenReturn(
            List.of(
                new OrderStatusCountRow(OrderStatus.PAYMENT_PENDING, 1L),
                new OrderStatusCountRow(OrderStatus.PAID, 2L)));

    SellerSaleOrderListResponse response =
        service.getSaleOrders(
            20L,
            "801",
            "TEST-2026",
            "2026-12-14T00:00:00Z",
            "2026-12-15T00:00:00Z",
            "PAYMENT_PENDING",
            1,
            20);

    ArgumentCaptor<SellerSaleOrderQuery> listCaptor =
        ArgumentCaptor.forClass(SellerSaleOrderQuery.class);
    verify(sellerSaleMapper).findSellerSaleOrders(listCaptor.capture());
    assertThat(listCaptor.getValue().status()).isEqualTo(OrderStatus.PAYMENT_PENDING);
    assertThat(listCaptor.getValue().keywordLike()).isEqualTo("%TEST-2026%");

    ArgumentCaptor<SellerSaleOrderCountQuery> countCaptor =
        ArgumentCaptor.forClass(SellerSaleOrderCountQuery.class);
    verify(sellerSaleMapper).countSellerSaleOrdersByStatus(countCaptor.capture());
    assertThat(countCaptor.getValue().keywordLike()).isEqualTo("%TEST-2026%");
    assertThat(countCaptor.getValue().fromUtc()).isEqualTo(LocalDateTime.of(2026, 12, 14, 0, 0));

    assertThat(response.items()).hasSize(1);
    assertThat(response.items().get(0).buyerNameMasked()).isEqualTo("김*시");
    assertThat(response.sale().id()).isEqualTo("801");
    assertThat(response.counts().all()).isEqualTo(3L);
    assertThat(response.counts().paymentPending()).isEqualTo(1L);
    assertThat(response.counts().paid()).isEqualTo(2L);

    // 0-row result still keeps sale context
    when(sellerSaleMapper.findSellerSaleOrders(any())).thenReturn(List.of());
    when(sellerSaleMapper.countSellerSaleOrdersByStatus(any())).thenReturn(List.of());

    SellerSaleOrderListResponse zeroResponse =
        service.getSaleOrders(20L, "801", "NO-MATCH", null, null, null, 1, 20);
    assertThat(zeroResponse.items()).isEmpty();
    assertThat(zeroResponse.sale().id()).isEqualTo("801");
    assertThat(zeroResponse.counts().all()).isEqualTo(0L);
  }

  @Test
  void getSaleOrdersReturns404WhenSaleNotOwnedBySeller() {
    when(sellerSaleMapper.findSellerSaleSummaryById(20L, 999L)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.getSaleOrders(20L, "999", null, null, null, null, 1, 20))
        .isInstanceOf(ApiException.class)
        .satisfies(ex ->
            assertThat(((ApiException) ex).errorCode())
                .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND));

    verify(sellerSaleMapper, never()).findSellerSaleOrders(any());
  }

  @Test
  void getSaleQuestionsExcludesOwnAnswerStatusFromCountsAndKeepsSaleContextOnZeroRows() {
    SaleSummaryRow sale = sampleSaleRow(801L, 20L, 30, 1, 1, false);
    QuestionRecord question =
        new QuestionRecord(
            1201L,
            801L,
            7L,
            "육아친구",
            "보관함 크기가 궁금합니다",
            "가로 세로 크기를 알려 주세요.",
            1251L,
            "가로 30cm, 세로 20cm입니다.",
            LocalDateTime.of(2026, 12, 14, 1, 5),
            LocalDateTime.of(2026, 12, 14, 1, 5),
            LocalDateTime.of(2026, 12, 14, 1, 0),
            LocalDateTime.of(2026, 12, 14, 1, 0));

    when(sellerSaleMapper.findSellerSaleSummaryById(20L, 801L)).thenReturn(Optional.of(sale));
    when(sellerSaleMapper.findSellerSaleQuestions(any())).thenReturn(List.of(question));
    when(sellerSaleMapper.countSellerSaleQuestions(any()))
        .thenReturn(new QuestionCounts(3L, 2L, 1L));

    SellerSaleQuestionListResponse response =
        service.getSaleQuestions(
            20L, "801", "보관함", "2026-12-14T00:00:00Z", "2026-12-15T00:00:00Z", "ANSWERED", 1, 20);

    ArgumentCaptor<SellerSaleQuestionQuery> listCaptor =
        ArgumentCaptor.forClass(SellerSaleQuestionQuery.class);
    verify(sellerSaleMapper).findSellerSaleQuestions(listCaptor.capture());
    assertThat(listCaptor.getValue().answerStatus()).isEqualTo("ANSWERED");
    assertThat(listCaptor.getValue().keywordLike()).isEqualTo("%보관함%");

    ArgumentCaptor<SellerSaleQuestionCountQuery> countCaptor =
        ArgumentCaptor.forClass(SellerSaleQuestionCountQuery.class);
    verify(sellerSaleMapper).countSellerSaleQuestions(countCaptor.capture());
    assertThat(countCaptor.getValue().keywordLike()).isEqualTo("%보관함%");

    assertThat(response.items()).hasSize(1);
    assertThat(response.items().get(0).answerStatus()).isEqualTo("ANSWERED");
    assertThat(response.items().get(0).canEdit()).isFalse();
    assertThat(response.items().get(0).canDelete()).isFalse();
    assertThat(response.sale().id()).isEqualTo("801");
    assertThat(response.counts().all()).isEqualTo(3L);
    assertThat(response.counts().waiting()).isEqualTo(2L);
    assertThat(response.counts().answered()).isEqualTo(1L);

    // 0-row result still keeps sale context
    when(sellerSaleMapper.findSellerSaleQuestions(any())).thenReturn(List.of());
    when(sellerSaleMapper.countSellerSaleQuestions(any()))
        .thenReturn(new QuestionCounts(0L, 0L, 0L));

    SellerSaleQuestionListResponse zeroResponse =
        service.getSaleQuestions(20L, "801", "없음", null, null, null, 1, 20);
    assertThat(zeroResponse.items()).isEmpty();
    assertThat(zeroResponse.sale().id()).isEqualTo("801");
    assertThat(zeroResponse.counts().all()).isEqualTo(0L);
  }

  @Test
  void getSaleQuestionsReturns404WhenSaleNotOwnedBySellerAnd400OnInvalidSaleId() {
    when(sellerSaleMapper.findSellerSaleSummaryById(20L, 999L)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.getSaleQuestions(20L, "999", null, null, null, null, 1, 20))
        .isInstanceOf(ApiException.class)
        .satisfies(ex ->
            assertThat(((ApiException) ex).errorCode())
                .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND));

    assertThatThrownBy(() -> service.getSaleQuestions(20L, "abc", null, null, null, "BAD", 1, 20))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields())
              .extracting(f -> f.field())
              .contains("sale_id", "answer_status");
        });
  }

  @Test
  void getSaleOrderDetailReturnsSnapshotAmountsMaskedRecipientAndPreservesOrderSnapshot() {
    String snapshotJson =
        """
        {
          "name": "주문 시점 아기 블록 세트",
          "model_name": "BLK-OLD-01",
          "brand": "꼬물토이",
          "attribute_values": {"material": "원목", "recommended_age": "12개월 이상"},
          "gallery": [],
          "description_doc": {"type": "doc", "content": []},
          "notice_fields": [{"field_key": "origin", "label": "제조국", "value": "한국", "source_field": "notice_values.origin"}],
          "seller": {
            "id": "20",
            "display_name": "꼬물 장난감 상점",
            "introduction": "소개",
            "customer_phone": "0212345678",
            "store_url": "https://example.com/store/20"
          }
        }
        """;
    SellerOrderDetailRow row =
        new SellerOrderDetailRow(
            901L,
            "TEST-20261214-000901",
            801L,
            2,
            24000L,
            3000L,
            51000L,
            OrderStatus.PAYMENT_PENDING,
            PaymentStatus.READY,
            OrderAllocationState.HELD,
            LocalDateTime.of(2026, 12, 14, 1, 0),
            LocalDateTime.of(2026, 12, 14, 1, 30),
            null,
            null,
            snapshotJson,
            "결제 완료 후 2영업일 이내 출고됩니다.",
            "enc:김예시",
            "enc:01012345678",
            "enc:서울특별시 강남구 테헤란로 152 (역삼동, 강남파이낸스센터)",
            "enc:101동 1001호");

    when(sellerSaleMapper.findSellerSaleOrderDetail(20L, 801L, 901L)).thenReturn(Optional.of(row));
    when(sellerSaleMapper.findLatestPaymentOperation(901L)).thenReturn(Optional.empty());

    SellerOrderDetailResponse response = service.getSaleOrderDetail(20L, "801", "901");

    assertThat(response.id()).isEqualTo("901");
    assertThat(response.orderNumber()).isEqualTo("TEST-20261214-000901");
    assertThat(response.saleId()).isEqualTo("801");
    assertThat(response.productName()).isEqualTo("주문 시점 아기 블록 세트");
    assertThat(response.quantity()).isEqualTo(2);
    assertThat(response.unitPrice()).isEqualTo(24000L);
    assertThat(response.deliveryFee()).isEqualTo(3000L);
    assertThat(response.totalAmount()).isEqualTo(51000L);
    assertThat(response.status()).isEqualTo("PAYMENT_PENDING");
    assertThat(response.paymentStatus()).isEqualTo("READY");
    assertThat(response.allocationState()).isEqualTo("HELD");
    assertThat(response.createdAt()).isEqualTo("2026-12-14T01:00:00.000000Z");
    assertThat(response.expiresAt()).isEqualTo("2026-12-14T01:30:00.000000Z");
    assertThat(response.paidAt()).isNull();
    assertThat(response.cancelledAt()).isNull();
    assertThat(response.productSnapshot().get("name").asString()).isEqualTo("주문 시점 아기 블록 세트");
    assertThat(response.productSnapshot().get("model_name").asString()).isEqualTo("BLK-OLD-01");
    assertThat(response.dispatchNotice()).isEqualTo("결제 완료 후 2영업일 이내 출고됩니다.");
    assertThat(response.recipientMasked().name()).isEqualTo("김*시");
    assertThat(response.recipientMasked().phone()).isEqualTo("010-****-5678");
    assertThat(response.recipientMasked().regionPath()).isEqualTo("서울특별시 강남구 역삼동");
    assertThat(response.recipientMasked().roadAddressMasked()).isEqualTo("서울특별시 강남구 테헤란로 ***");
    assertThat(response.recipientMasked().detailAddressMasked()).isEqualTo("***");
    assertThat(response.latestOperation()).isNull();
    assertThat(row.toString())
        .doesNotContain("김예시")
        .doesNotContain("01012345678")
        .doesNotContain("테헤란로 152")
        .doesNotContain("101동 1001호");
  }

  @Test
  void getSaleOrderDetailObservesCancelledAndCancelInProgressStates() {
    String snapshotJson = "{\"name\":\"주문 당시 상품명\"}";
    SellerOrderDetailRow cancelledRow =
        new SellerOrderDetailRow(
            902L,
            "TEST-20261214-000902",
            801L,
            1,
            24000L,
            3000L,
            27000L,
            OrderStatus.CANCELLED,
            PaymentStatus.CANCELLED,
            OrderAllocationState.RELEASED,
            LocalDateTime.of(2026, 12, 14, 1, 0),
            LocalDateTime.of(2026, 12, 14, 1, 30),
            LocalDateTime.of(2026, 12, 14, 1, 5),
            LocalDateTime.of(2026, 12, 14, 1, 10),
            snapshotJson,
            "출고 안내",
            "enc:홍길동",
            "enc:01099998888",
            "enc:경기도 성남시 분당구 판교역로 235",
            null);
    OrderPaymentOperationSummary cancelOp =
        new OrderPaymentOperationSummary(
            701L,
            "CANCEL",
            "BUYER",
            "SUCCEEDED",
            null,
            LocalDateTime.of(2026, 12, 14, 1, 10),
            LocalDateTime.of(2026, 12, 14, 1, 9),
            LocalDateTime.of(2026, 12, 14, 1, 10));

    when(sellerSaleMapper.findSellerSaleOrderDetail(20L, 801L, 902L))
        .thenReturn(Optional.of(cancelledRow));
    when(sellerSaleMapper.findLatestPaymentOperation(902L)).thenReturn(Optional.of(cancelOp));

    SellerOrderDetailResponse cancelled = service.getSaleOrderDetail(20L, "801", "902");
    assertThat(cancelled.status()).isEqualTo("CANCELLED");
    assertThat(cancelled.paymentStatus()).isEqualTo("CANCELLED");
    assertThat(cancelled.allocationState()).isEqualTo("RELEASED");
    assertThat(cancelled.paidAt()).isEqualTo("2026-12-14T01:05:00.000000Z");
    assertThat(cancelled.cancelledAt()).isEqualTo("2026-12-14T01:10:00.000000Z");
    assertThat(cancelled.recipientMasked().regionPath()).isEqualTo("경기도 성남시 분당구");
    assertThat(cancelled.recipientMasked().detailAddressMasked()).isNull();
    assertThat(cancelled.latestOperation()).isNotNull();
    assertThat(cancelled.latestOperation().id()).isEqualTo("701");
    assertThat(cancelled.latestOperation().kind()).isEqualTo("CANCEL");
    assertThat(cancelled.latestOperation().origin()).isEqualTo("BUYER");
    assertThat(cancelled.latestOperation().status()).isEqualTo("SUCCEEDED");

    SellerOrderDetailRow cancelFailedRow =
        new SellerOrderDetailRow(
            903L,
            "TEST-20261214-000903",
            801L,
            1,
            24000L,
            3000L,
            27000L,
            OrderStatus.PAID,
            PaymentStatus.SUCCEEDED,
            OrderAllocationState.SOLD,
            LocalDateTime.of(2026, 12, 14, 1, 0),
            LocalDateTime.of(2026, 12, 14, 1, 30),
            LocalDateTime.of(2026, 12, 14, 1, 5),
            null,
            snapshotJson,
            "출고 안내",
            "enc:홍길동",
            "enc:01099998888",
            "enc:경기도 성남시 분당구 판교역로 235",
            "enc:3층");
    OrderPaymentOperationSummary failedOp =
        new OrderPaymentOperationSummary(
            702L,
            "CANCEL",
            "BUYER",
            "FAILED",
            "PROVIDER_REJECTED",
            LocalDateTime.of(2026, 12, 14, 1, 12),
            LocalDateTime.of(2026, 12, 14, 1, 11),
            LocalDateTime.of(2026, 12, 14, 1, 12));

    when(sellerSaleMapper.findSellerSaleOrderDetail(20L, 801L, 903L))
        .thenReturn(Optional.of(cancelFailedRow));
    when(sellerSaleMapper.findLatestPaymentOperation(903L)).thenReturn(Optional.of(failedOp));

    SellerOrderDetailResponse cancelFailed = service.getSaleOrderDetail(20L, "801", "903");
    assertThat(cancelFailed.status()).isEqualTo("PAID");
    assertThat(cancelFailed.paymentStatus()).isEqualTo("SUCCEEDED");
    assertThat(cancelFailed.cancelledAt()).isNull();
    assertThat(cancelFailed.latestOperation().kind()).isEqualTo("CANCEL");
    assertThat(cancelFailed.latestOperation().status()).isEqualTo("FAILED");
    assertThat(cancelFailed.latestOperation().errorCode()).isEqualTo("PROVIDER_REJECTED");
  }

  @Test
  void getSaleOrderDetailRejectsCrossSaleOtherSellerAndInvalidPathIds() {
    when(sellerSaleMapper.findSellerSaleOrderDetail(20L, 802L, 901L)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.getSaleOrderDetail(20L, "802", "901"))
        .isInstanceOf(ApiException.class)
        .satisfies(ex ->
            assertThat(((ApiException) ex).errorCode())
                .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND));
    verify(sellerSaleMapper, never()).findLatestPaymentOperation(901L);

    assertThatThrownBy(() -> service.getSaleOrderDetail(20L, "0", "abc"))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields())
              .extracting(f -> f.field())
              .containsExactlyInAnyOrder("sale_id", "order_id");
        });
  }

  private static SaleSummaryRow sampleSaleRow(
      long id, long sellerId, int supply, int held, int sold, boolean restricted) {
    return new SaleSummaryRow(
        id,
        601L,
        "아기 블록 기본 세트",
        11L,
        sellerId,
        "꼬물 장난감 상점",
        "아이의 즐거운 놀이를 위한 장난감 상점입니다.",
        "0212345678",
        "https://example.com/store/20",
        501L,
        "PRODUCT_GALLERY",
        "image/jpeg",
        184320L,
        LocalDateTime.of(2026, 12, 14, 1, 0),
        24000L,
        3000L,
        LocalDateTime.of(2026, 12, 14, 0, 0),
        LocalDateTime.of(2026, 12, 14, 9, 0),
        supply,
        held,
        sold,
        restricted);
  }
}
