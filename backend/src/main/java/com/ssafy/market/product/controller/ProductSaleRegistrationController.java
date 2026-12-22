package com.ssafy.market.product.controller;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.auth.security.RequireRole;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.product.dto.request.ProductSaleRegisterRequest;
import com.ssafy.market.product.dto.request.ProductSaleReplaceRequest;
import com.ssafy.market.product.dto.response.SellerSaleRegistrationResponse;
import com.ssafy.market.product.service.ProductSaleRegistrationService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/seller/sales")
@Profile("!bootstrap")
@RequireRole(MemberRole.SELLER)
@RequiredArgsConstructor
public class ProductSaleRegistrationController {

  private final ProductSaleRegistrationService productSaleRegistrationService;

  @PostMapping
  public ResponseEntity<SellerSaleRegistrationResponse> registerSale(
      @RequestBody ProductSaleRegisterRequest request, HttpServletRequest httpRequest) {
    AuthenticatedMember member = requireAuthenticatedMember(httpRequest);
    SellerSaleRegistrationResponse response =
        productSaleRegistrationService.register(member.id(), request);
    return ResponseEntity.status(HttpStatus.CREATED).body(response);
  }

  @PutMapping("/{saleId}")
  public SellerSaleRegistrationResponse replaceSale(
      @PathVariable String saleId,
      @RequestBody ProductSaleReplaceRequest request,
      HttpServletRequest httpRequest) {
    return productSaleRegistrationService.replace(
        requireAuthenticatedMember(httpRequest).id(), saleId, request);
  }

  private AuthenticatedMember requireAuthenticatedMember(HttpServletRequest httpRequest) {
    if (httpRequest.getAttribute(MemberAuthInterceptor.MEMBER_ATTRIBUTE)
        instanceof AuthenticatedMember member) {
      return member;
    }
    throw new ApiException(CommonErrorCode.UNAUTHENTICATED);
  }
}
