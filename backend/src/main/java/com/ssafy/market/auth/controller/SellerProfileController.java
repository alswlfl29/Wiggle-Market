package com.ssafy.market.auth.controller;

import com.ssafy.market.auth.dto.request.SellerProfileUpdateRequest;
import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.auth.security.RequireRole;
import com.ssafy.market.auth.service.SellerProfileService;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.masking.SellerSelfProfileView;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/seller/profile")
@Profile("!bootstrap")
@RequireRole(MemberRole.SELLER)
@RequiredArgsConstructor
public class SellerProfileController {

  private final SellerProfileService sellerProfileService;

  @GetMapping
  public SellerSelfProfileView getMyProfile(HttpServletRequest request) {
    AuthenticatedMember member = requireAuthenticatedMember(request);
    return sellerProfileService.getMyProfile(member.id());
  }

  @PatchMapping
  public SellerSelfProfileView updateMyProfile(
      @RequestBody(required = false) SellerProfileUpdateRequest body, HttpServletRequest request) {
    AuthenticatedMember member = requireAuthenticatedMember(request);
    return sellerProfileService.updateMyProfile(member.id(), body);
  }

  private AuthenticatedMember requireAuthenticatedMember(HttpServletRequest request) {
    Object attribute = request.getAttribute(MemberAuthInterceptor.MEMBER_ATTRIBUTE);
    if (attribute instanceof AuthenticatedMember member) {
      return member;
    }
    throw new ApiException(CommonErrorCode.UNAUTHENTICATED);
  }
}
