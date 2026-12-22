package com.ssafy.market.question.mapper;

import com.ssafy.market.question.domain.AnswerRecord;
import com.ssafy.market.question.domain.NewAnswer;
import java.time.LocalDateTime;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AnswerMapper {
  boolean ownsQuestion(@Param("questionId") long questionId, @Param("sellerId") long sellerId);

  Optional<Long> findQuestionId(@Param("answerId") long answerId);

  Optional<AnswerRecord> lockAnswer(
      @Param("answerId") long answerId, @Param("questionId") long questionId);

  Optional<AnswerRecord> findAnswer(@Param("answerId") long answerId);

  int insertAnswer(NewAnswer answer);

  int linkAnswer(@Param("questionId") long questionId, @Param("answerId") long answerId);

  int unlinkAnswer(@Param("questionId") long questionId, @Param("answerId") long answerId);

  int updateAnswer(
      @Param("answerId") long answerId,
      @Param("body") String body,
      @Param("now") LocalDateTime now);
}
