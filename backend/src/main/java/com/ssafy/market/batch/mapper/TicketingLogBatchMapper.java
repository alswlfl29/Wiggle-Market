package com.ssafy.market.batch.mapper;

import com.ssafy.market.batch.domain.OrderLogRow;
import com.ssafy.market.batch.domain.OrderReservationLogRow;
import com.ssafy.market.batch.domain.PaymentOperationLogRow;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface TicketingLogBatchMapper {

  List<OrderReservationLogRow> findOrderReservationLogs(
      @Param("lastUpdatedAt") LocalDateTime lastUpdatedAt,
      @Param("lastId") Long lastId,
      @Param("limit") int limit);

  List<OrderLogRow> findOrderLogs(
      @Param("lastUpdatedAt") LocalDateTime lastUpdatedAt,
      @Param("lastId") Long lastId,
      @Param("limit") int limit);

  List<PaymentOperationLogRow> findPaymentOperationLogs(
      @Param("lastUpdatedAt") LocalDateTime lastUpdatedAt,
      @Param("lastId") Long lastId,
      @Param("limit") int limit);
}
