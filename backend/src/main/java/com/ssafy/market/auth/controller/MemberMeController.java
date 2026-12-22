package com.ssafy.market.auth.controller;

import com.ssafy.market.auth.dto.request.MemberProfileUpdateRequest;
import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.auth.security.RequireRole;
import com.ssafy.market.auth.service.MemberProfileService;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.masking.MemberSelfProfileView;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/me")
@Profile("!bootstrap")
@RequiredArgsConstructor
public class MemberMeController {

  private final MemberProfileService memberProfileService;

  @GetMapping
  public MemberSelfProfileView getMyProfile(HttpServletRequest request) {
    AuthenticatedMember member = requireAuthenticatedMember(request);
    return memberProfileService.getMyProfile(member.id());
  }

  @PatchMapping("/profile")
  @RequireRole(MemberRole.MEMBER)
  public MemberSelfProfileView updateMyProfile(
      @RequestBody MemberProfileUpdateRequest input, HttpServletRequest request) {
    return memberProfileService.updateMyProfile(requireAuthenticatedMember(request).id(), input);
  }

  private AuthenticatedMember requireAuthenticatedMember(HttpServletRequest request) {
    Object attribute = request.getAttribute(MemberAuthInterceptor.MEMBER_ATTRIBUTE);
    if (attribute instanceof AuthenticatedMember member) {
      return member;
    }
    throw new ApiException(CommonErrorCode.UNAUTHENTICATED);
  }
}
