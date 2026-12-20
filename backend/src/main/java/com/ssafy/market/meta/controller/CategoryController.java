package com.ssafy.market.meta.controller;

import com.ssafy.market.meta.dto.response.CategoryListResponse;
import com.ssafy.market.meta.service.CategoryService;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/categories")
@Profile("!bootstrap")
public class CategoryController {

  private final CategoryService categoryService;

  public CategoryController(CategoryService categoryService) {
    this.categoryService = categoryService;
  }

  @GetMapping
  public CategoryListResponse getCategories() {
    return categoryService.getCategories();
  }
}
