package com.ssafy.market.sale.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.market.order.domain.OrderStatus;
import com.ssafy.market.sale.domain.SaleDisplayStatus;
import com.ssafy.market.sale.domain.SellerQuestionFilter;
import com.ssafy.market.sale.domain.SellerSaleCountQuery;
import com.ssafy.market.sale.domain.SellerSaleListQuery;
import com.ssafy.market.sale.domain.SellerSaleOrderCountQuery;
import com.ssafy.market.sale.domain.SellerSaleOrderQuery;
import com.ssafy.market.sale.domain.SellerSaleQuestionCountQuery;
import com.ssafy.market.sale.domain.SellerSaleQuestionQuery;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** Explicit read-only MyBatis XML/SQL verification against local MySQL 8.4. */
@SpringBootTest(
    properties = {
      "app.security.pii.encryption-key=",
      "app.security.pii.require-key-on-startup=false",
      "app.security.jwt.signing-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="
    })
@ActiveProfiles("db")
@Transactional(readOnly = true)
class SellerSaleMapperReadOnlyIT {

  @Autowired private SellerSaleMapper sellerSaleMapper;

  @Test
  void executesAllSellerSaleReadOnlyQueriesOnRealMySql() {
    LocalDateTime from = LocalDateTime.of(2026, 1, 1, 0, 0);
    LocalDateTime to = LocalDateTime.of(2026, 12, 31, 0, 0);
    LocalDateTime now = LocalDateTime.of(2026, 6, 1, 0, 0);

    for (SaleDisplayStatus status : SaleDisplayStatus.values()) {
      for (SellerQuestionFilter filter : SellerQuestionFilter.values()) {
        assertThat(
                sellerSaleMapper.findSellerSales(
                    new SellerSaleListQuery(0L, "%test%", status, filter, from, to, now, 21, 0L)))
            .isEmpty();
      }
    }

    for (SellerQuestionFilter filter : SellerQuestionFilter.values()) {
      assertThat(
              sellerSaleMapper
                  .countSellerSalesByDisplayStatus(
                      new SellerSaleCountQuery(0L, "%test%", filter, from, to, now))
                  .all())
          .isZero();
    }

    assertThat(sellerSaleMapper.countOrdersBySaleIds(0L, List.of(0L))).isEmpty();
    assertThat(sellerSaleMapper.countQuestionsBySaleIds(0L, List.of(0L))).isEmpty();
    assertThat(sellerSaleMapper.findSellerSaleSummaryById(0L, 0L)).isEmpty();

    assertThat(
            sellerSaleMapper.findSellerSaleOrders(
                new SellerSaleOrderQuery(0L, 0L, "%TEST%", from, to, OrderStatus.PAID, 21, 0L)))
        .isEmpty();
    assertThat(sellerSaleMapper.findSellerSaleOrderDetail(0L, 0L, 0L)).isEmpty();
    assertThat(sellerSaleMapper.findLatestPaymentOperation(0L)).isEmpty();
    assertThat(
            sellerSaleMapper.countSellerSaleOrdersByStatus(
                new SellerSaleOrderCountQuery(0L, 0L, "%TEST%", from, to)))
        .isEmpty();

    assertThat(
            sellerSaleMapper.findSellerSaleQuestions(
                new SellerSaleQuestionQuery(0L, 0L, "%질문%", from, to, "WAITING", 21, 0L)))
        .isEmpty();
    assertThat(
            sellerSaleMapper.findSellerSaleQuestions(
                new SellerSaleQuestionQuery(0L, 0L, "%질문%", from, to, "ANSWERED", 21, 0L)))
        .isEmpty();
    assertThat(
            sellerSaleMapper
                .countSellerSaleQuestions(
                    new SellerSaleQuestionCountQuery(0L, 0L, "%질문%", from, to))
                .all())
        .isZero();
  }
}
