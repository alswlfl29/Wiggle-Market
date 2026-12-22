package com.ssafy.market.question.controller;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.MemberAuthWebConfig;
import com.ssafy.market.auth.security.MemberJwtService;
import com.ssafy.market.auth.security.MemberRoleMapper;
import com.ssafy.market.auth.security.SignedCsrfService;
import com.ssafy.market.common.config.WebCommonConfig;
import com.ssafy.market.common.error.GlobalExceptionHandler;
import com.ssafy.market.common.response.ApiResponseWrappingAdvice;
import com.ssafy.market.common.web.RequestTrackingFilter;
import com.ssafy.market.question.domain.QuestionLock;
import com.ssafy.market.question.domain.QuestionRecord;
import com.ssafy.market.question.mapper.QuestionMapper;
import com.ssafy.market.question.service.QuestionService;
import jakarta.servlet.http.Cookie;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(SellerQuestionController.class)
@Import({
  WebCommonConfig.class,
  MemberAuthInterceptor.class,
  MemberAuthWebConfig.class,
  RequestTrackingFilter.class,
  ApiResponseWrappingAdvice.class,
  GlobalExceptionHandler.class,
  QuestionService.class,
  com.ssafy.market.question.service.AnswerService.class
})
class SellerQuestionControllerMockMvcTest {
  @Autowired MockMvc mvc;
  @MockitoBean MemberJwtService jwt;
  @MockitoBean MemberRoleMapper roles;
  @MockitoBean SignedCsrfService csrf;
  @MockitoBean QuestionMapper mapper;
  @MockitoBean com.ssafy.market.question.mapper.AnswerMapper answers;
  static final LocalDateTime T = LocalDateTime.of(2026, 12, 22, 1, 0);

  QuestionRecord row() {
    return new QuestionRecord(12, 8, 7, "가상회원", "질문 제목", "질문 본문", null, null, null, null, T, T);
  }

  void auth(String role) {
    when(jwt.verify("test-token")).thenReturn(7L);
    when(roles.findCurrentRole(7)).thenReturn(Optional.of(role));
  }

  MockHttpServletRequestBuilder signed(MockHttpServletRequestBuilder r) {
    return r.cookie(new Cookie("wm_auth", "test-token"), new Cookie("wm_csrf", "test-csrf"))
        .header("Origin", "http://127.0.0.1:5173")
        .header("X-CSRF-Token", "test-csrf");
  }

  void allowWrites() {
    when(csrf.verify("test-token", "test-csrf", "test-csrf")).thenReturn(true);
  }

  @Test
  void allRoutesRequireAuthentication() throws Exception {
    for (var r :
        List.of(
            get("/api/v1/seller/sales/8/questions/12"),
            post("/api/v1/seller/questions/12/answers"),
            patch("/api/v1/seller/answers/15"),
            delete("/api/v1/seller/answers/15"))) {
      mvc.perform(r)
          .andExpect(status().isUnauthorized())
          .andExpect(header().string("Cache-Control", "no-store"));
    }
    verifyNoInteractions(mapper, answers);
  }

  @ParameterizedTest
  @ValueSource(strings = {"MEMBER", "ADMIN"})
  void onlySellerMayAccess(String role) throws Exception {
    auth(role);
    allowWrites();
    mvc.perform(signed(get("/api/v1/seller/sales/8/questions/12")))
        .andExpect(status().isForbidden());
    mvc.perform(
            signed(post("/api/v1/seller/questions/12/answers"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"답변\"}"))
        .andExpect(status().isForbidden());
    verifyNoInteractions(mapper, answers);
  }

  @Test
  void writesRequireCsrfAndTrustedOrigin() throws Exception {
    auth("SELLER");
    for (var r :
        List.of(
            post("/api/v1/seller/questions/12/answers"),
            patch("/api/v1/seller/answers/15"),
            delete("/api/v1/seller/answers/15")))
      mvc.perform(r.cookie(new Cookie("wm_auth", "test-token"))).andExpect(status().isForbidden());
    allowWrites();
    mvc.perform(
            delete("/api/v1/seller/answers/15")
                .cookie(new Cookie("wm_auth", "test-token"), new Cookie("wm_csrf", "test-csrf"))
                .header("X-CSRF-Token", "test-csrf")
                .header("Origin", "https://untrusted.example"))
        .andExpect(status().isForbidden());
    verifyNoInteractions(mapper, answers);
  }

  @Test
  void sellerDetailChecksSaleAndReturnsReadOnlyQuestion() throws Exception {
    auth("SELLER");
    when(mapper.findVisibleQuestion(12, 7, "SELLER")).thenReturn(Optional.of(row()));
    mvc.perform(signed(get("/api/v1/seller/sales/8/questions/12")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("12"))
        .andExpect(jsonPath("$.data.can_edit").value(false))
        .andExpect(jsonPath("$.data.can_delete").value(false));
    mvc.perform(signed(get("/api/v1/seller/sales/9/questions/12")))
        .andExpect(status().isNotFound());
  }

  @Test
  void deletedDetailContainsOnlyMinimumMetadata() throws Exception {
    auth("SELLER");
    when(mapper.findSellerDeletedQuestion(12, 8, 7))
        .thenReturn(
            Optional.of(new com.ssafy.market.question.domain.DeletedQuestionRecord(12, 9, T, T)));
    mvc.perform(signed(get("/api/v1/seller/sales/8/questions/12")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.author_id").value("9"))
        .andExpect(jsonPath("$.data.deleted_at").value("2026-12-22T01:00:00.000000Z"))
        .andExpect(jsonPath("$.data.title").doesNotExist())
        .andExpect(jsonPath("$.data.body").doesNotExist())
        .andExpect(jsonPath("$.data.author").doesNotExist())
        .andExpect(jsonPath("$.data.current_answer").doesNotExist());
    verify(mapper, never()).findVisibleQuestion(anyLong(), anyLong(), any());
  }

  void question(Long aid) {
    when(mapper.lockQuestion(12))
        .thenReturn(Optional.of(new QuestionLock(12, 9, "제목", "본문", aid, null)));
    when(answers.ownsQuestion(12, 7)).thenReturn(true);
  }

  com.ssafy.market.question.domain.AnswerRecord answer(boolean deleted) {
    return new com.ssafy.market.question.domain.AnswerRecord(
        15, 12, 7, deleted ? null : "답변", T, T, deleted ? T : null);
  }

  @Test
  void createsSnakeCaseAnswerEnvelope() throws Exception {
    auth("SELLER");
    allowWrites();
    question(null);
    when(answers.insertAnswer(any()))
        .thenAnswer(i -> {
          ((com.ssafy.market.question.domain.NewAnswer) i.getArgument(0)).setId(15L);
          return 1;
        });
    when(answers.linkAnswer(12, 15)).thenReturn(1);
    when(answers.findAnswer(15)).thenReturn(Optional.of(answer(false)));
    mvc.perform(
            signed(post("/api/v1/seller/questions/12/answers"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"답변\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.data.question_id").value("12"))
        .andExpect(jsonPath("$.data.current_answer.id").value("15"))
        .andExpect(jsonPath("$.data.answer_status").value("ANSWERED"));
  }

  @Test
  void updatesAnswerAndRepeatDeleteReturnsEmpty204() throws Exception {
    auth("SELLER");
    allowWrites();
    question(15L);
    when(answers.findQuestionId(15)).thenReturn(Optional.of(12L));
    when(answers.lockAnswer(15, 12)).thenReturn(Optional.of(answer(false)));
    when(answers.updateAnswer(eq(15L), eq("변경"), any())).thenReturn(1);
    when(answers.findAnswer(15)).thenReturn(Optional.of(answer(false)));
    mvc.perform(
            signed(patch("/api/v1/seller/answers/15"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"변경\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("15"))
        .andExpect(jsonPath("$.data.question_id").value("12"));
    when(answers.lockAnswer(15, 12)).thenReturn(Optional.of(answer(true)));
    mvc.perform(signed(delete("/api/v1/seller/answers/15")))
        .andExpect(status().isNoContent())
        .andExpect(content().string(""));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{}",
        "{\"body\":null}",
        "{\"body\":\" \"}",
        "{\"body\":\"답변\",\"author_id\":\"8\"}"
      })
  void invalidWriteBody(String body) throws Exception {
    auth("SELLER");
    allowWrites();
    for (var r :
        List.of(post("/api/v1/seller/questions/12/answers"), patch("/api/v1/seller/answers/15")))
      mvc.perform(signed(r).contentType(MediaType.APPLICATION_JSON).content(body))
          .andExpect(status().isBadRequest());
    verifyNoInteractions(mapper, answers);
  }

  @Test
  void hiddenQuestionAndDuplicateHaveContractErrors() throws Exception {
    auth("SELLER");
    allowWrites();
    mvc.perform(signed(get("/api/v1/seller/sales/8/questions/12")))
        .andExpect(status().isNotFound());
    question(15L);
    mvc.perform(
            signed(post("/api/v1/seller/questions/12/answers"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"답변\"}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error.code").value("ANSWER_EXISTS"));
  }
}
