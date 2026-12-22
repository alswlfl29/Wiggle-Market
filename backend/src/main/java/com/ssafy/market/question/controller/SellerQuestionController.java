package com.ssafy.market.question.controller;

import com.ssafy.market.auth.security.*;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.question.dto.request.AnswerWriteRequest;
import com.ssafy.market.question.dto.response.*;
import com.ssafy.market.question.service.AnswerService;
import com.ssafy.market.question.service.QuestionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("!bootstrap")
@RequestMapping("/seller")
@RequireRole(MemberRole.SELLER)
@RequiredArgsConstructor
public class SellerQuestionController {
  private final QuestionService questions;
  private final AnswerService answers;

  @GetMapping("/sales/{saleId}/questions/{questionId}")
  public Object detail(
      @PathVariable String saleId, @PathVariable String questionId, HttpServletRequest request) {
    return questions.sellerDetail(member(request).id(), saleId, questionId);
  }

  @PostMapping("/questions/{questionId}/answers")
  public ResponseEntity<AnswerCreatedResponse> create(
      @PathVariable String questionId,
      @Valid @RequestBody AnswerWriteRequest body,
      HttpServletRequest request) {
    var result = answers.create(member(request).id(), questionId, body);
    return ResponseEntity.created(
            URI.create("/api/v1/seller/answers/" + result.currentAnswer().id()))
        .body(result);
  }

  @PatchMapping("/answers/{answerId}")
  public AnswerResponse update(
      @PathVariable String answerId,
      @Valid @RequestBody AnswerWriteRequest body,
      HttpServletRequest request) {
    return answers.update(member(request).id(), answerId, body);
  }

  @DeleteMapping("/answers/{answerId}")
  public ResponseEntity<Void> delete(@PathVariable String answerId, HttpServletRequest request) {
    answers.delete(member(request).id(), answerId);
    return ResponseEntity.noContent().build();
  }

  private AuthenticatedMember member(HttpServletRequest r) {
    if (r.getAttribute(MemberAuthInterceptor.MEMBER_ATTRIBUTE) instanceof AuthenticatedMember m)
      return m;
    throw new ApiException(CommonErrorCode.UNAUTHENTICATED);
  }
}
