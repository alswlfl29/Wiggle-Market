package com.ssafy.market.message.controller;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.auth.security.RequireRole;
import com.ssafy.market.common.config.WebCommonConfig;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.response.PageResponse;
import com.ssafy.market.message.dto.response.ConversationDetailResponse;
import com.ssafy.market.message.dto.response.ConversationSummaryResponse;
import com.ssafy.market.message.service.ConversationCreateResult;
import com.ssafy.market.message.service.ConversationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("!bootstrap")
@RequireRole(MemberRole.MEMBER)
@RequiredArgsConstructor
public class ConversationController {

  private final ConversationService conversationService;

  @PostMapping("/trade-posts/{postId}/conversations")
  public ResponseEntity<ConversationDetailResponse> createOrGetConversation(
      @PathVariable("postId") @Pattern(regexp = "^[1-9][0-9]*$", message = "양의 정수 거래글 ID를 입력해 주세요.")
          String postId,
      HttpServletRequest request) {
    AuthenticatedMember member = requireAuthenticatedMember(request);
    ConversationCreateResult result =
        conversationService.createOrGetConversation(member.id(), postId);
    if (result.created()) {
      URI location =
          URI.create(WebCommonConfig.API_V1_PREFIX + "/conversations/" + result.detail().id());
      return ResponseEntity.created(location).body(result.detail());
    }
    return ResponseEntity.ok(result.detail());
  }

  @GetMapping("/me/conversations")
  public PageResponse<ConversationSummaryResponse> getMyConversations(
      @RequestParam(name = "perspective", required = false) String perspective,
      @RequestParam(name = "post_id", required = false) String postId,
      @RequestParam(name = "q", required = false) String query,
      @RequestParam(name = "page", required = false) Integer page,
      @RequestParam(name = "size", required = false) Integer size,
      HttpServletRequest request) {
    AuthenticatedMember member = requireAuthenticatedMember(request);
    return conversationService.getMyConversations(
        member.id(), perspective, postId, query, page, size);
  }

  @GetMapping("/conversations/{conversationId}")
  public ConversationDetailResponse getConversationDetail(
      @PathVariable("conversationId")
          @Pattern(regexp = "^[1-9][0-9]*$", message = "양의 정수 대화방 ID를 입력해 주세요.")
          String conversationId,
      HttpServletRequest request) {
    AuthenticatedMember member = requireAuthenticatedMember(request);
    return conversationService.getConversationDetail(member.id(), conversationId);
  }

  private AuthenticatedMember requireAuthenticatedMember(HttpServletRequest request) {
    Object attribute = request.getAttribute(MemberAuthInterceptor.MEMBER_ATTRIBUTE);
    if (attribute instanceof AuthenticatedMember member) {
      return member;
    }
    throw new ApiException(CommonErrorCode.UNAUTHENTICATED);
  }
}
