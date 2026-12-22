package com.ssafy.market.question.mapper;

import com.ssafy.market.question.domain.NewQuestion;
import com.ssafy.market.question.domain.QuestionLock;
import com.ssafy.market.question.domain.QuestionRecord;
import com.ssafy.market.question.dto.response.QuestionCounts;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface QuestionMapper {
  Optional<com.ssafy.market.question.domain.DeletedQuestionRecord> findSellerDeletedQuestion(
      @Param("questionId") long questionId,
      @Param("saleId") long saleId,
      @Param("sellerId") long sellerId);

  boolean saleExists(@Param("saleId") long saleId);

  int insertQuestion(NewQuestion question);

  Optional<QuestionRecord> findVisibleQuestion(
      @Param("id") long id, @Param("viewerId") long viewerId, @Param("role") String role);

  List<QuestionRecord> findMyQuestions(
      @Param("saleId") long saleId,
      @Param("authorId") long authorId,
      @Param("answerStatus") String answerStatus,
      @Param("limit") int limit,
      @Param("offset") long offset);

  QuestionCounts countMyQuestions(@Param("saleId") long saleId, @Param("authorId") long authorId);

  Optional<QuestionLock> lockQuestion(@Param("id") long id);

  Optional<Long> lockCurrentAnswer(@Param("id") long id, @Param("questionId") long questionId);

  int updateQuestion(
      @Param("id") long id,
      @Param("title") String title,
      @Param("body") String body,
      @Param("now") LocalDateTime now);

  int deleteAnswer(
      @Param("id") long id, @Param("questionId") long questionId, @Param("now") LocalDateTime now);

  int deleteQuestion(@Param("id") long id, @Param("now") LocalDateTime now);
}
