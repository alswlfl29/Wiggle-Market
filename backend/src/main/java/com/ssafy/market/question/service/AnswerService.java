package com.ssafy.market.question.service;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.common.web.ServerTime;
import com.ssafy.market.question.domain.*;
import com.ssafy.market.question.dto.request.AnswerWriteRequest;
import com.ssafy.market.question.dto.response.*;
import com.ssafy.market.question.error.QuestionErrorCode;
import com.ssafy.market.question.mapper.AnswerMapper;
import com.ssafy.market.question.mapper.QuestionMapper;
import java.time.*;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("!bootstrap")
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class AnswerService {
  private final AnswerMapper mapper;
  private final QuestionMapper questions;
  private final Clock clock;

  public AnswerCreatedResponse create(
      long sellerId, String questionId, AnswerWriteRequest request) {
    long id = parseId(questionId, "question_id");
    String body = body(request);
    QuestionLock q = ownQuestion(id, sellerId);
    if (q.deletedAt() != null) throw new ApiException(QuestionErrorCode.QUESTION_DELETED);
    if (q.answerId() != null) throw new ApiException(QuestionErrorCode.ANSWER_EXISTS);
    NewAnswer a = new NewAnswer(id, sellerId, body);
    changed(mapper.insertAnswer(a));
    changed(mapper.linkAnswer(id, a.getId()));
    AnswerResponse r = response(mapper.findAnswer(a.getId()).orElseThrow(AnswerService::missing));
    return new AnswerCreatedResponse(
        r.questionId(),
        new QuestionResponse.Answer(r.id(), r.body(), r.createdAt(), r.updatedAt()),
        "ANSWERED");
  }

  public AnswerResponse update(long sellerId, String answerId, AnswerWriteRequest request) {
    long id = parseId(answerId, "answer_id");
    String body = body(request);
    long qid = mapper.findQuestionId(id).orElseThrow(AnswerService::missing);
    QuestionLock q = ownQuestion(qid, sellerId);
    AnswerRecord a = ownAnswer(id, qid, sellerId);
    if (a.deletedAt() != null || q.deletedAt() != null || !Objects.equals(q.answerId(), id))
      throw new ApiException(CommonErrorCode.STATE_CONFLICT);
    if (!Objects.equals(body, a.body()))
      changed(mapper.updateAnswer(id, body, LocalDateTime.now(clock)));
    return response(mapper.findAnswer(id).orElseThrow(AnswerService::missing));
  }

  public void delete(long sellerId, String answerId) {
    long id = parseId(answerId, "answer_id");
    long qid = mapper.findQuestionId(id).orElseThrow(AnswerService::missing);
    QuestionLock q = ownQuestion(qid, sellerId);
    AnswerRecord a = ownAnswer(id, qid, sellerId);
    // An old retry must never unlink a newer current answer, including after question deletion.
    if (a.deletedAt() != null) return;
    if (q.deletedAt() != null || !Objects.equals(q.answerId(), id)) throw missing();
    changed(questions.deleteAnswer(id, qid, LocalDateTime.now(clock)));
    changed(mapper.unlinkAnswer(qid, id));
  }

  private QuestionLock ownQuestion(long id, long sellerId) {
    QuestionLock q = questions.lockQuestion(id).orElseThrow(AnswerService::missing);
    if (!mapper.ownsQuestion(id, sellerId)) throw missing();
    return q;
  }

  private AnswerRecord ownAnswer(long id, long qid, long sellerId) {
    AnswerRecord a = mapper.lockAnswer(id, qid).orElseThrow(AnswerService::missing);
    if (a.authorId() != sellerId) throw missing();
    return a;
  }

  private AnswerResponse response(AnswerRecord a) {
    return new AnswerResponse(
        Long.toString(a.id()),
        Long.toString(a.questionId()),
        a.body(),
        time(a.createdAt()),
        time(a.updatedAt()));
  }

  private String time(LocalDateTime t) {
    return ServerTime.format(t.toInstant(ZoneOffset.UTC));
  }

  private String body(AnswerWriteRequest r) {
    if (r == null || r.body() == null) throw invalid("body");
    String s = r.body().strip();
    if (s.isBlank() || s.codePointCount(0, s.length()) > 2000) throw invalid("body");
    return s;
  }

  private long parseId(String s, String field) {
    if (s == null || !s.matches("[1-9][0-9]*")) throw invalid(field);
    try {
      return Long.parseLong(s);
    } catch (NumberFormatException e) {
      throw invalid(field);
    }
  }

  private static ApiException missing() {
    return new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND);
  }

  private void changed(int n) {
    if (n != 1) throw new ApiException(CommonErrorCode.STATE_CONFLICT);
  }

  private ApiException invalid(String field) {
    return new ApiException(
        CommonErrorCode.INVALID_INPUT,
        "입력값을 확인해 주세요.",
        List.of(new FieldErrorItem(field, "INVALID_VALUE", "입력값의 형식과 범위를 확인해 주세요.")));
  }
}
