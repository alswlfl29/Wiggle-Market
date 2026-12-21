package com.ssafy.market.meta.controller;

import com.ssafy.market.auth.security.PublicApi;
import com.ssafy.market.meta.dto.response.CategoryListResponse;
import com.ssafy.market.meta.dto.response.RegistrationPolicyResponse;
import com.ssafy.market.meta.service.CategoryPolicyService;
import com.ssafy.market.meta.service.CategoryService;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/categories")
@Profile("!bootstrap")
@RequiredArgsConstructor
public class CategoryController {

  private final CategoryService categoryService;
  private final CategoryPolicyService categoryPolicyService;

  @GetMapping
  @PublicApi
  public CategoryListResponse getCategories() {
    return categoryService.getCategories();
  }

  @GetMapping("/{categoryId}/registration-policy")
  @PublicApi
  public RegistrationPolicyResponse getRegistrationPolicy(
      @PathVariable("categoryId")
          @Pattern(regexp = "^[1-9][0-9]*$", message = "양의 정수 품목 ID를 입력해 주세요.")
          String categoryId) {
    return categoryPolicyService.getRegistrationPolicy(categoryId);
  }
}
