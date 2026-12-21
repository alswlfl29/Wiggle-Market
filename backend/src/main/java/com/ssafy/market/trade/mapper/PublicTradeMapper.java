package com.ssafy.market.trade.mapper;

import com.ssafy.market.trade.domain.TradeListQuery;
import com.ssafy.market.trade.domain.TradeSummaryRow;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface PublicTradeMapper {
  List<TradeSummaryRow> findPublicTradePosts(TradeListQuery query);
}
