package com.ssafy.market.report.controller;

import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.MemberAuthWebConfig;
import com.ssafy.market.auth.security.MemberJwtService;
import com.ssafy.market.auth.security.MemberRoleMapper;
import com.ssafy.market.auth.security.SignedCsrfService;
import com.ssafy.market.common.config.WebCommonConfig;
import com.ssafy.market.common.error.GlobalExceptionHandler;
import com.ssafy.market.common.response.ApiResponseWrappingAdvice;
import com.ssafy.market.common.web.RequestTrackingFilter;
import com.ssafy.market.report.domain.MyReportRecord;
import com.ssafy.market.report.domain.NewReport;
import com.ssafy.market.report.domain.ReportTradePostContext;
import com.ssafy.market.report.mapper.ReportMapper;
import com.ssafy.market.report.service.ReportService;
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

@WebMvcTest(controllers = ReportController.class)
@Import({
  WebCommonConfig.class,
  MemberAuthInterceptor.class,
  MemberAuthWebConfig.class,
  RequestTrackingFilter.class,
  ApiResponseWrappingAdvice.class,
  GlobalExceptionHandler.class,
  ReportService.class
})
class ReportControllerMockMvcTest {

  private static final String UTC_MICROS_REGEX =
      "^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{6}Z$";
  private static final String ORIGIN = "http://127.0.0.1:5173";
  private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 12, 22, 1, 0, 0);

  @Autowired private MockMvc mockMvc;

  @MockitoBean private MemberJwtService memberJwtService;
  @MockitoBean private MemberRoleMapper memberRoleMapper;
  @MockitoBean private SignedCsrfService signedCsrfService;
  @MockitoBean private ReportMapper reportMapper;

  @Test
  void createReportSuccessReturns201WithLocationAndNoStore() throws Exception {
    authenticateMember(8L);
    when(reportMapper.findTradePostContext(101L))
        .thenReturn(Optional.of(new ReportTradePostContext(101L, 7L, null)));
    when(reportMapper.existsDuplicateReport(8L, 101L, 7L)).thenReturn(false);
    when(reportMapper.insertReport(any(NewReport.class)))
        .thenAnswer(inv -> {
          NewReport report = inv.getArgument(0);
          report.setId(901L);
          return 1;
        });
    when(reportMapper.findReportCreatedAt(901L)).thenReturn(Optional.of(CREATED_AT));

    mockMvc
        .perform(
            signed(post("/api/v1/reports"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"trade_post_id":"101","reason_code":"CONDITION_MISMATCH","body":"상태가 설명과 다릅니다."}
                    """))
        .andExpect(status().isCreated())
        .andExpect(header().string("Location", "/api/v1/me/reports/901"))
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.data.id").value("901"))
        .andExpect(jsonPath("$.data.created_at").value("2026-12-22T01:00:00.000000Z"))
        .andExpect(jsonPath("$.meta.request_id").isNotEmpty())
        .andExpect(jsonPath("$.meta.server_time").value(matchesPattern(UTC_MICROS_REGEX)));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"trade_post_id\":\"101\",\"reported_member_id\":\"7\",\"reason_code\":\"OTHER\",\"body\":\"테스트\"}",
        "{\"trade_post_id\":\"101\",\"sale_id\":\"55\",\"reason_code\":\"OTHER\",\"body\":\"테스트\"}",
        "{\"trade_post_id\":\"101\",\"image_ids\":[\"1\"],\"reason_code\":\"OTHER\",\"body\":\"테스트\"}"
      })
  void createReportRejectsUnknownFieldsWith400UnknownField(String payload) throws Exception {
    authenticateMember(8L);

    mockMvc
        .perform(
            signed(post("/api/v1/reports"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload))
        .andExpect(status().isBadRequest())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.error.code").value("UNKNOWN_FIELD"))
        .andExpect(jsonPath("$.meta.request_id").isNotEmpty());

    verifyNoInteractions(reportMapper);
  }

  @Test
  void createReportErrorResponsesMatchApiContract() throws Exception {
    authenticateMember(8L);

    mockMvc
        .perform(
            signed(post("/api/v1/reports"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason_code\":\"OTHER\",\"body\":\"대상 누락\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.meta.request_id").isNotEmpty());

    when(reportMapper.findTradePostContext(999L)).thenReturn(Optional.empty());
    mockMvc
        .perform(
            signed(post("/api/v1/reports"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"trade_post_id\":\"999\",\"reason_code\":\"OTHER\",\"body\":\"미존재 글\"}"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error.code").value("RESOURCE_NOT_FOUND"));

    when(reportMapper.findTradePostContext(101L))
        .thenReturn(Optional.of(new ReportTradePostContext(101L, 8L, null)));
    mockMvc
        .perform(
            signed(post("/api/v1/reports"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"trade_post_id\":\"101\",\"reason_code\":\"OTHER\",\"body\":\"본인 글\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("OWN_REPORT_TARGET"));

    when(reportMapper.findTradePostContext(102L))
        .thenReturn(Optional.of(new ReportTradePostContext(102L, 7L, null)));
    when(reportMapper.existsDuplicateReport(8L, 102L, 7L)).thenReturn(true);
    mockMvc
        .perform(
            signed(post("/api/v1/reports"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"trade_post_id\":\"102\",\"reason_code\":\"OTHER\",\"body\":\"중복 신고\"}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error.code").value("DUPLICATE_REPORT"));
  }

  @Test
  void requiresAuthenticationAndRejectsSellerAndAdminRoles() throws Exception {
    for (var req :
        List.of(
            post("/api/v1/reports")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"trade_post_id\":\"101\",\"reason_code\":\"OTHER\",\"body\":\"테스트\"}"),
            get("/api/v1/me/reports"),
            get("/api/v1/me/reports/901"))) {
      mockMvc
          .perform(req)
          .andExpect(status().isUnauthorized())
          .andExpect(header().string("Cache-Control", "no-store"))
          .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
    }

    for (String role : List.of("SELLER", "ADMIN")) {
      authenticateRole(50L, role);
      mockMvc
          .perform(
              signed(post("/api/v1/reports"), 50L)
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(
                      "{\"trade_post_id\":\"101\",\"reason_code\":\"OTHER\",\"body\":\"테스트\"}"))
          .andExpect(status().isForbidden())
          .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

      mockMvc
          .perform(get("/api/v1/me/reports").cookie(new Cookie("wm_auth", "tok-50")))
          .andExpect(status().isForbidden())
          .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

      mockMvc
          .perform(get("/api/v1/me/reports/901").cookie(new Cookie("wm_auth", "tok-50")))
          .andExpect(status().isForbidden())
          .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    verifyNoInteractions(reportMapper);
  }

  @Test
  void getMyReportsReturns200WithPaginationAndRejectsInvalidPageOrSize() throws Exception {
    authenticateMember(8L);
    when(reportMapper.findMyReports(8L, 21, 0))
        .thenReturn(
            List.of(
                new MyReportRecord(
                    901L, 101L, "유모차", null, "CONDITION_MISMATCH", "상태 불일치", CREATED_AT)));

    mockMvc
        .perform(
            get("/api/v1/me/reports")
                .param("page", "1")
                .param("size", "20")
                .cookie(new Cookie("wm_auth", "tok-8")))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.data.items.length()").value(1))
        .andExpect(jsonPath("$.data.items[0].id").value("901"))
        .andExpect(jsonPath("$.data.items[0].target.type").value("TRADE_POST"))
        .andExpect(jsonPath("$.data.items[0].target.id").value("101"))
        .andExpect(jsonPath("$.data.items[0].target.title").value("유모차"))
        .andExpect(jsonPath("$.data.items[0].conversation_id").value(nullValue()))
        .andExpect(jsonPath("$.data.page").value(1))
        .andExpect(jsonPath("$.data.size").value(20))
        .andExpect(jsonPath("$.data.has_next").value(false));

    mockMvc
        .perform(
            get("/api/v1/me/reports")
                .param("page", "0")
                .param("size", "20")
                .cookie(new Cookie("wm_auth", "tok-8")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

    mockMvc
        .perform(
            get("/api/v1/me/reports")
                .param("page", "1")
                .param("size", "101")
                .cookie(new Cookie("wm_auth", "tok-8")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
  }

  @Test
  void getMyReportDetailReturns200AndHandlesInvalidOrMissingReport() throws Exception {
    authenticateMember(8L);
    when(reportMapper.findMyReportById(901L, 8L))
        .thenReturn(
            Optional.of(
                new MyReportRecord(901L, 101L, "유모차", 401L, "NO_SHOW", "약속 노쇼", CREATED_AT)));
    when(reportMapper.findMyReportById(999L, 8L)).thenReturn(Optional.empty());

    mockMvc
        .perform(get("/api/v1/me/reports/901").cookie(new Cookie("wm_auth", "tok-8")))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.data.id").value("901"))
        .andExpect(jsonPath("$.data.target.type").value("TRADE_POST"))
        .andExpect(jsonPath("$.data.target.id").value("101"))
        .andExpect(jsonPath("$.data.target.title").value("유모차"))
        .andExpect(jsonPath("$.data.conversation_id").value("401"))
        .andExpect(jsonPath("$.data.reason_code").value("NO_SHOW"))
        .andExpect(jsonPath("$.data.body").value("약속 노쇼"))
        .andExpect(jsonPath("$.data.created_at").value("2026-12-22T01:00:00.000000Z"));

    mockMvc
        .perform(get("/api/v1/me/reports/abc").cookie(new Cookie("wm_auth", "tok-8")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

    mockMvc
        .perform(get("/api/v1/me/reports/999").cookie(new Cookie("wm_auth", "tok-8")))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error.code").value("RESOURCE_NOT_FOUND"));
  }

  private void authenticateMember(long memberId) {
    authenticateRole(memberId, "MEMBER");
  }

  private void authenticateRole(long memberId, String role) {
    String token = "tok-" + memberId;
    String csrfToken = "csrf-" + memberId;
    when(memberJwtService.verify(token)).thenReturn(memberId);
    when(memberRoleMapper.findCurrentRole(memberId)).thenReturn(Optional.of(role));
    when(signedCsrfService.verify(token, csrfToken, csrfToken)).thenReturn(true);
  }

  private MockHttpServletRequestBuilder signed(MockHttpServletRequestBuilder builder) {
    return signed(builder, 8L);
  }

  private MockHttpServletRequestBuilder signed(
      MockHttpServletRequestBuilder builder, long memberId) {
    return builder
        .accept(MediaType.APPLICATION_JSON)
        .cookie(new Cookie("wm_auth", "tok-" + memberId), new Cookie("wm_csrf", "csrf-" + memberId))
        .header("Origin", ORIGIN)
        .header("X-CSRF-Token", "csrf-" + memberId);
  }
}
