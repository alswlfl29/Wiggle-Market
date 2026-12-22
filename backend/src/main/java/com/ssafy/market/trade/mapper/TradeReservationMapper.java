package com.ssafy.market.trade.mapper;

import com.ssafy.market.trade.domain.ConversationLockRow;
import com.ssafy.market.trade.domain.NewSystemMessageCommand;
import com.ssafy.market.trade.domain.NewTradeReservationCommand;
import com.ssafy.market.trade.domain.SystemMessageRow;
import com.ssafy.market.trade.domain.TradeReservationRow;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface TradeReservationMapper {

  List<TradeReservationRow> lockReservationsByPostId(@Param("postId") long postId);

  Optional<ConversationLockRow> lockConversationById(@Param("conversationId") long conversationId);

  Optional<String> findMemberNicknameById(@Param("memberId") long memberId);

  Optional<SystemMessageRow> findSystemMessage(
      @Param("conversationId") long conversationId,
      @Param("reservationId") long reservationId,
      @Param("systemEvent") String systemEvent);

  int markPostReserved(@Param("postId") long postId, @Param("updatedAt") LocalDateTime updatedAt);

  int insertReservation(NewTradeReservationCommand command);

  int insertSystemMessage(NewSystemMessageCommand command);

  int advanceConversationLastMessage(
      @Param("conversationId") long conversationId,
      @Param("lastSequence") long lastSequence,
      @Param("lastMessageAt") LocalDateTime lastMessageAt);
}
