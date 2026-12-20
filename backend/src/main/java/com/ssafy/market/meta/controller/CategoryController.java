package com.ssafy.market.meta.controller;

import com.ssafy.market.meta.dto.response.CategoryListResponse;
import com.ssafy.market.meta.service.CategoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/categories")
@Profile("!bootstrap")
@RequiredArgsConstructor
public class CategoryController {

  private final CategoryService categoryService;

  @GetMapping
  public CategoryListResponse getCategories() {
    return categoryService.getCategories();
  }
}
