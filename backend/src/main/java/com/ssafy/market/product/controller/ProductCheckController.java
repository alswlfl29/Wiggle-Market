package com.ssafy.market.product.controller;

import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.auth.security.RequireRole;
import com.ssafy.market.product.dto.request.ProductCheckRequest;
import com.ssafy.market.product.dto.response.ProductCheckAssessmentResponse;
import com.ssafy.market.product.service.ProductCheckService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("!bootstrap")
@RequestMapping("/seller/product-checks")
@RequiredArgsConstructor
public class ProductCheckController {

  private final ProductCheckService productCheckService;

  @PostMapping
  @RequireRole(MemberRole.SELLER)
  public ResponseEntity<ProductCheckAssessmentResponse> checkProduct(
      @RequestBody ProductCheckRequest request) {
    return ResponseEntity.ok(productCheckService.assess(request));
  }
}
