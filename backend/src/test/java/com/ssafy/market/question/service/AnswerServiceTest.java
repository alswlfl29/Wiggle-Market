package com.ssafy.market.question.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ssafy.market.common.error.*;
import com.ssafy.market.question.domain.*;
import com.ssafy.market.question.dto.request.AnswerWriteRequest;
import com.ssafy.market.question.error.QuestionErrorCode;
import com.ssafy.market.question.mapper.*;
import java.time.*;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AnswerServiceTest {
  @Mock AnswerMapper mapper;
  @Mock QuestionMapper questions;
  AnswerService service;
  static final LocalDateTime T = LocalDateTime.of(2026, 12, 22, 1, 0);

  @BeforeEach
  void setup() {
    service =
        new AnswerService(
            mapper, questions, Clock.fixed(T.toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
  }

  QuestionLock question(Long aid, boolean deleted) {
    return new QuestionLock(
        12, 7, deleted ? null : "제목", deleted ? null : "본문", aid, deleted ? T : null);
  }

  AnswerRecord answer(long author, boolean deleted) {
    return new AnswerRecord(15, 12, author, deleted ? null : "답변", T, T, deleted ? T : null);
  }

  void ownQuestion(Long aid, boolean deleted) {
    when(questions.lockQuestion(12)).thenReturn(Optional.of(question(aid, deleted)));
    when(mapper.ownsQuestion(12, 9)).thenReturn(true);
  }

  void ownAnswer(boolean deleted) {
    when(mapper.findQuestionId(15)).thenReturn(Optional.of(12L));
    when(mapper.lockAnswer(15, 12)).thenReturn(Optional.of(answer(9, deleted)));
  }

  void error(Runnable run, ErrorCode code) {
    assertThatThrownBy(run::run)
        .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
  }

  @Test
  void createsUnderQuestionLockAndUsesNewGeneratedId() {
    ownQuestion(null, false);
    when(mapper.insertAnswer(any()))
        .thenAnswer(i -> {
          NewAnswer a = i.getArgument(0);
          assertThat(a.getAuthorId()).isEqualTo(9);
          assertThat(a.getBody()).isEqualTo("😀".repeat(2000));
          a.setId(15L);
          return 1;
        });
    when(mapper.linkAnswer(12, 15)).thenReturn(1);
    when(mapper.findAnswer(15)).thenReturn(Optional.of(answer(9, false)));
    var result = service.create(9, "12", new AnswerWriteRequest("  " + "😀".repeat(2000) + "  "));
    assertThat(result.currentAnswer().id()).isEqualTo("15");
    assertThat(result.answerStatus()).isEqualTo("ANSWERED");
    var order = inOrder(questions, mapper);
    order.verify(questions).lockQuestion(12);
    order.verify(mapper).ownsQuestion(12, 9);
    order.verify(mapper).insertAnswer(any());
    order.verify(mapper).linkAnswer(12, 15);
    verify(questions, never()).updateQuestion(anyLong(), any(), any(), any());
  }

  @Test
  void rejectsDeletedQuestionAndDuplicate() {
    ownQuestion(null, true);
    error(
        () -> service.create(9, "12", new AnswerWriteRequest("답변")),
        QuestionErrorCode.QUESTION_DELETED);
    when(questions.lockQuestion(12)).thenReturn(Optional.of(question(15L, false)));
    error(
        () -> service.create(9, "12", new AnswerWriteRequest("답변")),
        QuestionErrorCode.ANSWER_EXISTS);
    verify(mapper, never()).insertAnswer(any());
  }

  @Test
  void hidesOtherSellerQuestion() {
    when(questions.lockQuestion(12)).thenReturn(Optional.of(question(null, false)));
    error(
        () -> service.create(9, "12", new AnswerWriteRequest("답변")),
        CommonErrorCode.RESOURCE_NOT_FOUND);
    verify(mapper, never()).insertAnswer(any());
  }

  @Test
  void editsCurrentAnswerAfterQuestionThenAnswerLock() {
    ownQuestion(15L, false);
    ownAnswer(false);
    when(mapper.updateAnswer(15, "새 답변", T)).thenReturn(1);
    when(mapper.findAnswer(15))
        .thenReturn(Optional.of(new AnswerRecord(15, 12, 9, "새 답변", T, T, null)));
    assertThat(service.update(9, "15", new AnswerWriteRequest(" 새 답변 ")).body()).isEqualTo("새 답변");
    var order = inOrder(questions, mapper);
    order.verify(mapper).findQuestionId(15);
    order.verify(questions).lockQuestion(12);
    order.verify(mapper).ownsQuestion(12, 9);
    order.verify(mapper).lockAnswer(15, 12);
    verify(questions, never()).updateQuestion(anyLong(), any(), any(), any());
  }

  @Test
  void deletesBodyAndUnlinksOnlyCurrentId() {
    ownQuestion(15L, false);
    ownAnswer(false);
    when(questions.deleteAnswer(15, 12, T)).thenReturn(1);
    when(mapper.unlinkAnswer(12, 15)).thenReturn(1);
    service.delete(9, "15");
    var order = inOrder(questions, mapper);
    order.verify(questions).lockQuestion(12);
    order.verify(mapper).lockAnswer(15, 12);
    order.verify(questions).deleteAnswer(15, 12, T);
    order.verify(mapper).unlinkAnswer(12, 15);
  }

  @Test
  void oldDeletedRetryDoesNotTouchNewAnswer() {
    ownQuestion(22L, false);
    ownAnswer(true);
    service.delete(9, "15");
    verify(mapper, never()).unlinkAnswer(anyLong(), anyLong());
    verify(questions, never()).deleteAnswer(anyLong(), anyLong(), any());
    error(
        () -> service.update(9, "15", new AnswerWriteRequest("과거 수정")),
        CommonErrorCode.STATE_CONFLICT);
  }

  @Test
  void repeatDeleteAfterQuestionDeletionIsSafe() {
    ownQuestion(null, true);
    ownAnswer(true);
    service.delete(9, "15");
    verify(mapper, never()).unlinkAnswer(anyLong(), anyLong());
  }

  @Test
  void rejectsNonCurrentLiveAnswer() {
    ownQuestion(22L, false);
    ownAnswer(false);
    error(
        () -> service.update(9, "15", new AnswerWriteRequest("수정")),
        CommonErrorCode.STATE_CONFLICT);
    error(() -> service.delete(9, "15"), CommonErrorCode.RESOURCE_NOT_FOUND);
  }

  @Test
  void rejectsAnotherAuthorsAnswer() {
    ownQuestion(15L, false);
    when(mapper.findQuestionId(15)).thenReturn(Optional.of(12L));
    when(mapper.lockAnswer(15, 12)).thenReturn(Optional.of(answer(10, false)));
    error(() -> service.delete(9, "15"), CommonErrorCode.RESOURCE_NOT_FOUND);
  }

  @ParameterizedTest
  @ValueSource(strings = {"0", "-1", "01", "9223372036854775808", "abc"})
  void rejectsIds(String id) {
    error(() -> service.create(9, id, new AnswerWriteRequest("답변")), CommonErrorCode.INVALID_INPUT);
    verifyNoInteractions(mapper, questions);
  }

  @Test
  void rejectsInvalidBodiesBeforeLocking() {
    for (String body : new String[] {null, " ", "가".repeat(2001)})
      error(
          () -> service.create(9, "12", new AnswerWriteRequest(body)),
          CommonErrorCode.INVALID_INPUT);
    verifyNoInteractions(mapper, questions);
  }

  @Test
  void failedLinkRaisesConflictForTransactionRollback() {
    ownQuestion(null, false);
    when(mapper.insertAnswer(any()))
        .thenAnswer(i -> {
          ((NewAnswer) i.getArgument(0)).setId(15L);
          return 1;
        });
    error(
        () -> service.create(9, "12", new AnswerWriteRequest("답변")),
        CommonErrorCode.STATE_CONFLICT);
  }
}
