package com.ssafy.market.trade.mapper;

import com.ssafy.market.trade.domain.TradeDetailRow;
import com.ssafy.market.trade.domain.TradeImageRow;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface TradeDetailMapper {

  Optional<TradeDetailRow> findPublicTradeDetailById(@Param("postId") long postId);

  List<TradeImageRow> findTradePostImages(@Param("postId") long postId);
}
