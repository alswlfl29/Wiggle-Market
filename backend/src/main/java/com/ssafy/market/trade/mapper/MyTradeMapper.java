package com.ssafy.market.trade.mapper;

import com.ssafy.market.trade.domain.MyTradeHistoryRow;
import com.ssafy.market.trade.domain.MyTradePostRow;
import com.ssafy.market.trade.domain.TradePerspective;
import com.ssafy.market.trade.domain.TradeReservationStatus;
import com.ssafy.market.trade.domain.TradeStatus;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface MyTradeMapper {

  List<MyTradePostRow> findMyTradePosts(
      @Param("authorId") long authorId,
      @Param("keywordLike") String keywordLike,
      @Param("status") TradeStatus status,
      @Param("limitPlusOne") int limitPlusOne,
      @Param("offset") long offset);

  List<MyTradeHistoryRow> findMyTradeHistories(
      @Param("memberId") long memberId,
      @Param("perspective") TradePerspective perspective,
      @Param("status") TradeReservationStatus status,
      @Param("limitPlusOne") int limitPlusOne,
      @Param("offset") long offset);
}
