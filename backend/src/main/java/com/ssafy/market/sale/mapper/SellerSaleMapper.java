package com.ssafy.market.sale.mapper;

import com.ssafy.market.order.domain.OrderPaymentOperationSummary;
import com.ssafy.market.order.domain.OrderStatusCountRow;
import com.ssafy.market.question.domain.QuestionRecord;
import com.ssafy.market.question.dto.response.QuestionCounts;
import com.ssafy.market.sale.domain.SaleOrderStatusCountRow;
import com.ssafy.market.sale.domain.SaleQuestionCountRow;
import com.ssafy.market.sale.domain.SaleSummaryRow;
import com.ssafy.market.sale.domain.SellerOrderDetailRow;
import com.ssafy.market.sale.domain.SellerOrderSummaryRow;
import com.ssafy.market.sale.domain.SellerSaleCountQuery;
import com.ssafy.market.sale.domain.SellerSaleListQuery;
import com.ssafy.market.sale.domain.SellerSaleOrderCountQuery;
import com.ssafy.market.sale.domain.SellerSaleOrderQuery;
import com.ssafy.market.sale.domain.SellerSaleQuestionCountQuery;
import com.ssafy.market.sale.domain.SellerSaleQuestionQuery;
import com.ssafy.market.sale.dto.response.SellerSaleStatusCountsResponse;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface SellerSaleMapper {

  List<SaleSummaryRow> findSellerSales(SellerSaleListQuery query);

  SellerSaleStatusCountsResponse countSellerSalesByDisplayStatus(SellerSaleCountQuery query);

  List<SaleOrderStatusCountRow> countOrdersBySaleIds(
      @Param("sellerId") long sellerId, @Param("saleIds") List<Long> saleIds);

  List<SaleQuestionCountRow> countQuestionsBySaleIds(
      @Param("sellerId") long sellerId, @Param("saleIds") List<Long> saleIds);

  Optional<SaleSummaryRow> findSellerSaleSummaryById(
      @Param("sellerId") long sellerId, @Param("saleId") long saleId);

  List<SellerOrderSummaryRow> findSellerSaleOrders(SellerSaleOrderQuery query);

  Optional<SellerOrderDetailRow> findSellerSaleOrderDetail(
      @Param("sellerId") long sellerId,
      @Param("saleId") long saleId,
      @Param("orderId") long orderId);

  Optional<OrderPaymentOperationSummary> findLatestPaymentOperation(@Param("orderId") long orderId);

  List<OrderStatusCountRow> countSellerSaleOrdersByStatus(SellerSaleOrderCountQuery query);

  List<QuestionRecord> findSellerSaleQuestions(SellerSaleQuestionQuery query);

  QuestionCounts countSellerSaleQuestions(SellerSaleQuestionCountQuery query);
}
