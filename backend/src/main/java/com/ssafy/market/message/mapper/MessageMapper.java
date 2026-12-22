package com.ssafy.market.message.mapper;

import com.ssafy.market.message.domain.MessageConversationState;
import com.ssafy.market.message.domain.MessageRecord;
import com.ssafy.market.message.domain.NewUserMessage;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface MessageMapper {
  Optional<Long> findParticipantAuthorId(
      @Param("conversationId") long conversationId, @Param("memberId") long memberId);

  Optional<MessageConversationState> findConversation(@Param("conversationId") long conversationId);

  Optional<MessageConversationState> lockConversation(@Param("conversationId") long conversationId);

  Optional<MessageRecord> findBySenderAndRequest(
      @Param("senderId") long senderId, @Param("clientRequestId") String clientRequestId);

  Optional<MessageRecord> findMessage(@Param("id") long id);

  List<MessageRecord> findMessages(
      @Param("conversationId") long conversationId,
      @Param("after") Long after,
      @Param("before") Long before,
      @Param("limit") int limit);

  int insertMessage(NewUserMessage message);

  int advanceConversation(
      @Param("conversationId") long conversationId,
      @Param("sequenceNo") long sequenceNo,
      @Param("createdAt") LocalDateTime createdAt);

  int saveSeen(
      @Param("conversationId") long conversationId,
      @Param("isAuthor") boolean isAuthor,
      @Param("sequenceNo") long sequenceNo);

  long countNewMessages(
      @Param("conversationId") long conversationId,
      @Param("memberId") long memberId,
      @Param("seenSequence") long seenSequence);
}
