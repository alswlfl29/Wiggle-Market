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
import com.ssafy.market.question.domain.NewQuestion;
import com.ssafy.market.question.domain.QuestionLock;
import com.ssafy.market.question.domain.QuestionRecord;
import com.ssafy.market.question.dto.response.QuestionCounts;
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

@WebMvcTest(QuestionController.class)
@Import({
  WebCommonConfig.class,
  MemberAuthInterceptor.class,
  MemberAuthWebConfig.class,
  RequestTrackingFilter.class,
  ApiResponseWrappingAdvice.class,
  GlobalExceptionHandler.class,
  QuestionService.class
})
class QuestionControllerMockMvcTest {
  @Autowired MockMvc mvc;
  @MockitoBean MemberJwtService jwt;
  @MockitoBean MemberRoleMapper roles;
  @MockitoBean SignedCsrfService csrf;
  @MockitoBean QuestionMapper mapper;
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
            get("/api/v1/sales/8/my-questions"),
            get("/api/v1/questions/12"),
            post("/api/v1/sales/8/questions"),
            patch("/api/v1/questions/12"),
            delete("/api/v1/questions/12"))) {
      mvc.perform(r)
          .andExpect(status().isUnauthorized())
          .andExpect(header().string("Cache-Control", "no-store"));
    }
    verifyNoInteractions(mapper);
  }

  @Test
  void rejectsSellerWritesAndAdminDetail() throws Exception {
    auth("SELLER");
    mvc.perform(
            signed(post("/api/v1/sales/8/questions"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"제목\",\"body\":\"본문\"}"))
        .andExpect(status().isForbidden());
    auth("ADMIN");
    mvc.perform(signed(get("/api/v1/questions/12"))).andExpect(status().isForbidden());
    verifyNoInteractions(mapper);
  }

  @Test
  void unsafeMethodsRequireValidCsrfAndOrigin() throws Exception {
    auth("MEMBER");
    for (var r :
        List.of(
            post("/api/v1/sales/8/questions"),
            patch("/api/v1/questions/12"),
            delete("/api/v1/questions/12"))) {
      mvc.perform(r.cookie(new Cookie("wm_auth", "test-token"))).andExpect(status().isForbidden());
    }
    allowWrites();
    mvc.perform(
            delete("/api/v1/questions/12")
                .cookie(new Cookie("wm_auth", "test-token"), new Cookie("wm_csrf", "test-csrf"))
                .header("X-CSRF-Token", "test-csrf")
                .header("Origin", "https://untrusted.example"))
        .andExpect(status().isForbidden());
    verifyNoInteractions(mapper);
  }

  @Test
  void createsQuestionWithServerAuthorAndSnakeCaseEnvelope() throws Exception {
    auth("MEMBER");
    allowWrites();
    when(mapper.saleExists(8)).thenReturn(true);
    when(mapper.insertQuestion(any()))
        .thenAnswer(inv -> {
          NewQuestion q = inv.getArgument(0);
          q.setId(12L);
          return 1;
        });
    when(mapper.findVisibleQuestion(12, 7, "MEMBER")).thenReturn(Optional.of(row()));
    mvc.perform(
            signed(post("/api/v1/sales/8/questions"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"제목\",\"body\":\"본문\"}"))
        .andExpect(status().isCreated())
        .andExpect(header().string("Location", "/api/v1/questions/12"))
        .andExpect(jsonPath("$.data.sale_id").value("8"))
        .andExpect(jsonPath("$.data.author.id").value("7"))
        .andExpect(jsonPath("$.data.answer_status").value("WAITING"))
        .andExpect(jsonPath("$.data.can_edit").value(true))
        .andExpect(jsonPath("$.data.created_at").value("2026-12-22T01:00:00.000000Z"));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{}",
        "{\"title\":null}",
        "{\"body\":null}",
        "{\"title\":\" \"}",
        "{\"author_id\":\"9\"}",
        "{\"body\":\"새 본문\",\"title\":null}"
      })
  void rejectsInvalidPatches(String body) throws Exception {
    auth("MEMBER");
    allowWrites();
    mvc.perform(
            signed(patch("/api/v1/questions/12"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isBadRequest());
    verifyNoInteractions(mapper);
  }

  @Test
  void titleOnlyPatchIsAllowedAndReturnsQuestion() throws Exception {
    auth("MEMBER");
    allowWrites();
    when(mapper.lockQuestion(12))
        .thenReturn(Optional.of(new QuestionLock(12, 7, "제목", "본문", null, null)));
    when(mapper.updateQuestion(eq(12L), eq("변경"), eq("본문"), any())).thenReturn(1);
    when(mapper.findVisibleQuestion(12, 7, "MEMBER")).thenReturn(Optional.of(row()));
    mvc.perform(
            signed(patch("/api/v1/questions/12"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"변경\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("12"));
  }

  @Test
  void listIncludesPrivateCountsAndPagination() throws Exception {
    auth("MEMBER");
    when(mapper.saleExists(8)).thenReturn(true);
    when(mapper.countMyQuestions(8, 7)).thenReturn(new QuestionCounts(2, 1, 1));
    when(mapper.findMyQuestions(8, 7, "WAITING", 21, 0)).thenReturn(List.of(row()));
    mvc.perform(signed(get("/api/v1/sales/8/my-questions")).param("answer_status", "WAITING"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.counts.all").value(2))
        .andExpect(jsonPath("$.data.items[0].id").value("12"))
        .andExpect(jsonPath("$.data.has_next").value(false));
  }

  @Test
  void repeatOwnDeleteHasNoBodyAndDeletedDetailIsNotFound() throws Exception {
    auth("MEMBER");
    allowWrites();
    when(mapper.lockQuestion(12))
        .thenReturn(Optional.of(new QuestionLock(12, 7, null, null, null, T)));
    mvc.perform(signed(delete("/api/v1/questions/12")))
        .andExpect(status().isNoContent())
        .andExpect(content().string(""));
    mvc.perform(signed(get("/api/v1/questions/12")))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error.code").value("RESOURCE_NOT_FOUND"))
        .andExpect(jsonPath("$.data").doesNotExist());
  }
}
