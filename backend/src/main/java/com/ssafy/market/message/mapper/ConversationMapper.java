package com.ssafy.market.message.mapper;

import com.ssafy.market.message.domain.ConversationRecord;
import com.ssafy.market.message.domain.NewConversation;
import com.ssafy.market.message.domain.TradePostConversationContext;
import com.ssafy.market.message.domain.TradeReservationSnapshot;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ConversationMapper {

  Optional<TradePostConversationContext> findTradePostContext(@Param("postId") long postId);

  Optional<Long> findConversationIdByPostAndRequester(
      @Param("postId") long postId, @Param("requesterId") long requesterId);

  int insertConversation(NewConversation conversation);

  Optional<ConversationRecord> findConversationDetail(
      @Param("conversationId") long conversationId, @Param("viewerId") long viewerId);

  List<ConversationRecord> findConversationsByAuthor(
      @Param("authorId") long authorId,
      @Param("postId") Long postId,
      @Param("qPattern") String qPattern,
      @Param("limit") int limit,
      @Param("offset") int offset);

  List<ConversationRecord> findConversationsByRequester(
      @Param("requesterId") long requesterId,
      @Param("postId") Long postId,
      @Param("qPattern") String qPattern,
      @Param("limit") int limit,
      @Param("offset") int offset);

  Optional<TradeReservationSnapshot> findCurrentReservationByPostId(@Param("postId") long postId);
}
