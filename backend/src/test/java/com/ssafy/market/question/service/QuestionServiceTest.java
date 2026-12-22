package com.ssafy.market.question.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.ErrorCode;
import com.ssafy.market.question.domain.NewQuestion;
import com.ssafy.market.question.domain.QuestionLock;
import com.ssafy.market.question.domain.QuestionRecord;
import com.ssafy.market.question.dto.request.QuestionPatchRequest;
import com.ssafy.market.question.dto.request.QuestionWriteRequest;
import com.ssafy.market.question.dto.response.QuestionCounts;
import com.ssafy.market.question.error.QuestionErrorCode;
import com.ssafy.market.question.mapper.QuestionMapper;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class QuestionServiceTest {
  @Mock QuestionMapper mapper;
  QuestionService service;
  static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 22, 1, 0);

  @BeforeEach
  void setup() {
    service =
        new QuestionService(mapper, Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
  }

  QuestionRecord row(Long answerId) {
    return new QuestionRecord(
        12,
        8,
        7,
        "테스트회원",
        "제목",
        "본문",
        answerId,
        answerId == null ? null : "답변",
        answerId == null ? null : NOW,
        answerId == null ? null : NOW,
        NOW,
        NOW);
  }

  QuestionLock locked(long author, Long answer, boolean deleted) {
    return new QuestionLock(
        12, author, deleted ? null : "제목", deleted ? null : "본문", answer, deleted ? NOW : null);
  }

  void visible(Long answer) {
    when(mapper.findVisibleQuestion(12, 7, "MEMBER")).thenReturn(Optional.of(row(answer)));
  }

  @Test
  void createsWithoutPurchaseAndAcceptsUnicodeBoundaries() {
    when(mapper.saleExists(8)).thenReturn(true);
    when(mapper.insertQuestion(any()))
        .thenAnswer(inv -> {
          NewQuestion q = inv.getArgument(0);
          q.setId(12L);
          return 1;
        });
    visible(null);
    service.create(7, "8", new QuestionWriteRequest("😀".repeat(100), "가".repeat(1000)));
    verify(mapper)
        .insertQuestion(
            argThat(q ->
                q.getAuthorId() == 7
                    && q.getTitle().codePointCount(0, q.getTitle().length()) == 100));
  }

  @ParameterizedTest
  @ValueSource(strings = {"", " ", "\t\n"})
  void rejectsBlankTitle(String title) {
    assertCode(
        () -> service.create(7, "8", new QuestionWriteRequest(title, "본문")),
        CommonErrorCode.INVALID_INPUT);
    verifyNoInteractions(mapper);
  }

  @Test
  void rejectsOverlongTitleAndBody() {
    assertCode(
        () -> service.create(7, "8", new QuestionWriteRequest("가".repeat(101), "본문")),
        CommonErrorCode.INVALID_INPUT);
    assertCode(
        () -> service.create(7, "8", new QuestionWriteRequest("제목", "가".repeat(1001))),
        CommonErrorCode.INVALID_INPUT);
    verifyNoInteractions(mapper);
  }

  @Test
  void missingSaleCannotBeCreatedOrListed() {
    assertCode(
        () -> service.create(7, "8", new QuestionWriteRequest("제목", "본문")),
        CommonErrorCode.RESOURCE_NOT_FOUND);
    assertCode(() -> service.list(7, "8", null, null, null), CommonErrorCode.RESOURCE_NOT_FOUND);
    verify(mapper, never()).insertQuestion(any());
  }

  @Test
  void listsOwnQuestionsWithIndependentCountsAndLookahead() {
    when(mapper.saleExists(8)).thenReturn(true);
    when(mapper.countMyQuestions(8, 7)).thenReturn(new QuestionCounts(3, 2, 1));
    when(mapper.findMyQuestions(8, 7, "WAITING", 2, 0)).thenReturn(List.of(row(null), row(null)));
    var result = service.list(7, "8", "WAITING", 1, 1);
    assertThat(result.hasNext()).isTrue();
    assertThat(result.items()).hasSize(1);
    assertThat(result.counts()).isEqualTo(new QuestionCounts(3, 2, 1));
    assertThat(result.items().getFirst().canEdit()).isTrue();
  }

  @Test
  void emptyPageKeepsOwnCountsAndLargeOffsetDoesNotOverflow() {
    when(mapper.saleExists(8)).thenReturn(true);
    when(mapper.countMyQuestions(8, 7)).thenReturn(new QuestionCounts(3, 2, 1));
    when(mapper.findMyQuestions(8, 7, null, 101, 214748364600L)).thenReturn(List.of());
    var result = service.list(7, "8", null, Integer.MAX_VALUE, 100);
    assertThat(result.items()).isEmpty();
    assertThat(result.hasNext()).isFalse();
    assertThat(result.counts().all()).isEqualTo(3);
  }

  @Test
  void rejectsBadFiltersAndPageRanges() {
    assertCode(() -> service.list(7, "8", "ALL", 1, 20), CommonErrorCode.INVALID_INPUT);
    assertCode(() -> service.list(7, "8", null, 0, 20), CommonErrorCode.INVALID_INPUT);
    assertCode(() -> service.list(7, "8", null, 1, 101), CommonErrorCode.INVALID_INPUT);
    verifyNoInteractions(mapper);
  }

  @ParameterizedTest
  @ValueSource(strings = {"0", "-1", "01", "abc", "9223372036854775808"})
  void rejectsInvalidIds(String id) {
    assertCode(
        () -> service.detail(new AuthenticatedMember(7, MemberRole.MEMBER), id),
        CommonErrorCode.INVALID_INPUT);
    verifyNoInteractions(mapper);
  }

  @Test
  void hidesUnauthorizedAndDeletedDetailsAndRejectsAdmin() {
    assertCode(
        () -> service.detail(new AuthenticatedMember(99, MemberRole.MEMBER), "12"),
        CommonErrorCode.RESOURCE_NOT_FOUND);
    assertCode(
        () -> service.detail(new AuthenticatedMember(99, MemberRole.SELLER), "12"),
        CommonErrorCode.RESOURCE_NOT_FOUND);
    assertCode(
        () -> service.detail(new AuthenticatedMember(99, MemberRole.ADMIN), "12"),
        CommonErrorCode.FORBIDDEN);
  }

  @Test
  void sellerMayReadButCannotEditOrDeleteThroughDetailMetadata() {
    when(mapper.findVisibleQuestion(12, 50, "SELLER")).thenReturn(Optional.of(row(null)));
    var response = service.detail(new AuthenticatedMember(50, MemberRole.SELLER), "12");
    assertThat(response.canEdit()).isFalse();
    assertThat(response.canDelete()).isFalse();
  }

  @Test
  void answeredQuestionCannotBeEdited() {
    when(mapper.lockQuestion(12)).thenReturn(Optional.of(locked(7, 22L, false)));
    assertCode(
        () -> service.update(7, "12", patch("변경", null)),
        QuestionErrorCode.QUESTION_ALREADY_ANSWERED);
    verify(mapper, never()).updateQuestion(anyLong(), anyString(), anyString(), any());
  }

  @Test
  void editAfterAnswerRemovalAndPartialUpdatePreserveOtherField() {
    when(mapper.lockQuestion(12)).thenReturn(Optional.of(locked(7, null, false)));
    when(mapper.updateQuestion(12, "변경", "본문", NOW)).thenReturn(1);
    visible(null);
    service.update(7, "12", patch(" 변경 ", null));
    var order = inOrder(mapper);
    order.verify(mapper).lockQuestion(12);
    order.verify(mapper).updateQuestion(12, "변경", "본문", NOW);
  }

  @Test
  void noOpDoesNotChangeQuestionTimestamp() {
    when(mapper.lockQuestion(12)).thenReturn(Optional.of(locked(7, null, false)));
    visible(null);
    service.update(7, "12", patch("제목", null));
    verify(mapper, never()).updateQuestion(anyLong(), anyString(), anyString(), any());
  }

  @Test
  void rejectsEmptyOrBlankPatch() {
    assertCode(() -> service.update(7, "12", patch(null, null)), CommonErrorCode.INVALID_INPUT);
    assertCode(() -> service.update(7, "12", patch(null, " ")), CommonErrorCode.INVALID_INPUT);
    verifyNoInteractions(mapper);
  }

  @Test
  void nonOwnerCannotEditOrDeleteEvenAlreadyDeleted() {
    when(mapper.lockQuestion(12)).thenReturn(Optional.of(locked(8, null, true)));
    assertCode(
        () -> service.update(7, "12", patch("변경", null)), CommonErrorCode.RESOURCE_NOT_FOUND);
    assertCode(() -> service.delete(7, "12"), CommonErrorCode.RESOURCE_NOT_FOUND);
    verify(mapper, never()).deleteQuestion(anyLong(), any());
  }

  @Test
  void deletesAnsweredQuestionByLockingQuestionThenCurrentAnswerAndErasingBoth() {
    when(mapper.lockQuestion(12)).thenReturn(Optional.of(locked(7, 22L, false)));
    when(mapper.lockCurrentAnswer(22, 12)).thenReturn(Optional.of(22L));
    when(mapper.deleteAnswer(22, 12, NOW)).thenReturn(1);
    when(mapper.deleteQuestion(12, NOW)).thenReturn(1);
    service.delete(7, "12");
    var order = inOrder(mapper);
    order.verify(mapper).lockQuestion(12);
    order.verify(mapper).lockCurrentAnswer(22, 12);
    order.verify(mapper).deleteAnswer(22, 12, NOW);
    order.verify(mapper).deleteQuestion(12, NOW);
  }

  @Test
  void repeatedOwnDeletionDoesNotTouchAnswersAgain() {
    when(mapper.lockQuestion(12)).thenReturn(Optional.of(locked(7, null, true)));
    service.delete(7, "12");
    verify(mapper, never()).deleteQuestion(anyLong(), any());
    verify(mapper, never()).lockCurrentAnswer(anyLong(), anyLong());
  }

  @Test
  void missingCurrentAnswerStopsDeletionInsteadOfLeavingPartialState() {
    when(mapper.lockQuestion(12)).thenReturn(Optional.of(locked(7, 22L, false)));
    assertCode(() -> service.delete(7, "12"), CommonErrorCode.STATE_CONFLICT);
    verify(mapper, never()).deleteQuestion(anyLong(), any());
  }

  @Test
  void deletedQuestionCannotBeEditedOrReturned() {
    when(mapper.lockQuestion(12)).thenReturn(Optional.of(locked(7, null, true)));
    assertCode(
        () -> service.update(7, "12", patch("변경", null)), CommonErrorCode.RESOURCE_NOT_FOUND);
    verify(mapper, never()).findVisibleQuestion(anyLong(), anyLong(), anyString());
  }

  private QuestionPatchRequest patch(String title, String body) {
    QuestionPatchRequest request = new QuestionPatchRequest();
    request.setTitle(title);
    request.setBody(body);
    return request;
  }

  private void assertCode(Runnable operation, ErrorCode code) {
    assertThatThrownBy(operation::run)
        .isInstanceOfSatisfying(
            ApiException.class, ex -> assertThat(ex.errorCode()).isEqualTo(code));
  }
}
