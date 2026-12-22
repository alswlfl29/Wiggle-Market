package com.ssafy.market.question.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.market.question.dto.response.QuestionCounts;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** Opt-in: only non-locking SELECTs; never changes local data. */
@SpringBootTest(
    properties = {
      "app.security.pii.require-key-on-startup=false",
      "app.security.jwt.signing-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="
    })
@ActiveProfiles("db")
@Transactional(readOnly = true)
class QuestionMapperReadOnlyIT {
  @Autowired QuestionMapper mapper;
  @Autowired AnswerMapper answers;

  @Test
  void executesPrivateReadQueriesOnMySql() {
    assertThat(mapper.saleExists(0)).isFalse();
    assertThat(mapper.findSellerDeletedQuestion(0, 0, 0)).isEmpty();
    assertThat(answers.ownsQuestion(0, 0)).isFalse();
    assertThat(answers.findQuestionId(0)).isEmpty();
    assertThat(answers.findAnswer(0)).isEmpty();
    assertThat(mapper.findVisibleQuestion(0, 0, "MEMBER")).isEmpty();
    assertThat(mapper.findVisibleQuestion(0, 0, "SELLER")).isEmpty();
    assertThat(mapper.findMyQuestions(0, 0, null, 21, 0)).isEmpty();
    assertThat(mapper.findMyQuestions(0, 0, "WAITING", 21, 0)).isEmpty();
    assertThat(mapper.findMyQuestions(0, 0, "ANSWERED", 21, 0)).isEmpty();
    assertThat(mapper.countMyQuestions(0, 0)).isEqualTo(new QuestionCounts(0, 0, 0));
  }
}
