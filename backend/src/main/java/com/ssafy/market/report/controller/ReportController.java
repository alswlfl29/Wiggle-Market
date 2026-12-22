package com.ssafy.market.report.controller;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.auth.security.RequireRole;
import com.ssafy.market.common.config.WebCommonConfig;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.response.PageResponse;
import com.ssafy.market.report.dto.request.CreateReportRequest;
import com.ssafy.market.report.dto.response.CreateReportResponse;
import com.ssafy.market.report.dto.response.MyReportResponse;
import com.ssafy.market.report.service.ReportService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("!bootstrap")
@RequireRole(MemberRole.MEMBER)
@RequiredArgsConstructor
public class ReportController {

  private final ReportService reportService;

  @PostMapping("/reports")
  public ResponseEntity<CreateReportResponse> createReport(
      @RequestBody CreateReportRequest requestBody, HttpServletRequest request) {
    AuthenticatedMember member = requireAuthenticatedMember(request);
    CreateReportResponse response = reportService.createReport(member.id(), requestBody);
    URI location = URI.create(WebCommonConfig.API_V1_PREFIX + "/me/reports/" + response.id());
    return ResponseEntity.created(location).body(response);
  }

  @GetMapping("/me/reports")
  public PageResponse<MyReportResponse> getMyReports(
      @RequestParam(name = "page", required = false) Integer page,
      @RequestParam(name = "size", required = false) Integer size,
      HttpServletRequest request) {
    AuthenticatedMember member = requireAuthenticatedMember(request);
    return reportService.getMyReports(member.id(), page, size);
  }

  @GetMapping("/me/reports/{reportId}")
  public MyReportResponse getMyReportDetail(
      @PathVariable("reportId")
          @Pattern(regexp = "^[1-9][0-9]*$", message = "양의 정수 신고 ID를 입력해 주세요.")
          String reportId,
      HttpServletRequest request) {
    AuthenticatedMember member = requireAuthenticatedMember(request);
    return reportService.getMyReportDetail(member.id(), reportId);
  }

  private AuthenticatedMember requireAuthenticatedMember(HttpServletRequest request) {
    Object attribute = request.getAttribute(MemberAuthInterceptor.MEMBER_ATTRIBUTE);
    if (attribute instanceof AuthenticatedMember member) {
      return member;
    }
    throw new ApiException(CommonErrorCode.UNAUTHENTICATED);
  }
}
