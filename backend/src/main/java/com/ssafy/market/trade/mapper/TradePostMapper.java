package com.ssafy.market.trade.mapper;

import com.ssafy.market.trade.domain.NewTradePostCommand;
import com.ssafy.market.trade.domain.TradePostImageLink;
import com.ssafy.market.trade.domain.TradePostLockRow;
import com.ssafy.market.trade.domain.UpdateTradePostCommand;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface TradePostMapper {

  int insertTradePost(NewTradePostCommand command);

  Optional<TradePostLockRow> lockTradePostById(@Param("postId") long postId);

  int updateTradePost(UpdateTradePostCommand command);

  int softDeleteTradePost(
      @Param("postId") long postId, @Param("deletedAt") LocalDateTime deletedAt);

  int deleteTradePostImages(@Param("postId") long postId);

  int insertTradePostImages(@Param("images") List<TradePostImageLink> images);
}
