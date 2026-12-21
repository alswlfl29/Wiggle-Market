package com.ssafy.market.meta.controller;

import com.ssafy.market.auth.security.PublicApi;
import com.ssafy.market.meta.dto.request.RegionResolveRequest;
import com.ssafy.market.meta.dto.response.RegionListResponse;
import com.ssafy.market.meta.dto.response.RegionResponse;
import com.ssafy.market.meta.service.RegionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/regions")
@Profile("!bootstrap")
@RequiredArgsConstructor
public class RegionController {

  private final RegionService regionService;

  @GetMapping
  @PublicApi
  public RegionListResponse getRegions(
      @RequestParam(name = "parent_id", required = false)
          @Pattern(regexp = "^[1-9][0-9]*$", message = "양의 정수 ID를 입력해 주세요.")
          String parentId) {
    return regionService.getRegions(parentId);
  }

  @PostMapping("/resolve")
  @PublicApi
  public RegionResponse resolveRegion(@Valid @RequestBody RegionResolveRequest request) {
    return regionService.resolveRegion(request);
  }
}
