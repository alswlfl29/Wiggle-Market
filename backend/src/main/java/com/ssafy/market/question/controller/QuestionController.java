package com.ssafy.market.question.controller;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.auth.security.RequireRole;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.question.dto.request.QuestionPatchRequest;
import com.ssafy.market.question.dto.request.QuestionWriteRequest;
import com.ssafy.market.question.dto.response.QuestionPageResponse;
import com.ssafy.market.question.dto.response.QuestionResponse;
import com.ssafy.market.question.service.QuestionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("!bootstrap")
@RequiredArgsConstructor
public class QuestionController {
  private final QuestionService service;

  @GetMapping("/sales/{saleId}/my-questions")
  @RequireRole(MemberRole.MEMBER)
  public QuestionPageResponse list(
      @PathVariable String saleId,
      @RequestParam(name = "answer_status", required = false) String status,
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size,
      HttpServletRequest request) {
    return service.list(member(request).id(), saleId, status, page, size);
  }

  @PostMapping("/sales/{saleId}/questions")
  @RequireRole(MemberRole.MEMBER)
  public ResponseEntity<QuestionResponse> create(
      @PathVariable String saleId,
      @Valid @RequestBody QuestionWriteRequest body,
      HttpServletRequest request) {
    QuestionResponse result = service.create(member(request).id(), saleId, body);
    return ResponseEntity.created(URI.create("/api/v1/questions/" + result.id())).body(result);
  }

  @GetMapping("/questions/{questionId}")
  public QuestionResponse detail(@PathVariable String questionId, HttpServletRequest request) {
    return service.detail(member(request), questionId);
  }

  @PatchMapping("/questions/{questionId}")
  @RequireRole(MemberRole.MEMBER)
  public QuestionResponse update(
      @PathVariable String questionId,
      @Valid @RequestBody QuestionPatchRequest body,
      HttpServletRequest request) {
    return service.update(member(request).id(), questionId, body);
  }

  @DeleteMapping("/questions/{questionId}")
  @RequireRole(MemberRole.MEMBER)
  public ResponseEntity<Void> delete(@PathVariable String questionId, HttpServletRequest request) {
    service.delete(member(request).id(), questionId);
    return ResponseEntity.noContent().build();
  }

  private AuthenticatedMember member(HttpServletRequest request) {
    if (request.getAttribute(MemberAuthInterceptor.MEMBER_ATTRIBUTE)
        instanceof AuthenticatedMember member) {
      return member;
    }
    throw new ApiException(CommonErrorCode.UNAUTHENTICATED);
  }
}
