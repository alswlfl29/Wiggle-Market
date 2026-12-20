package com.ssafy.market.meta.controller;

import com.ssafy.market.meta.dto.request.RegionResolveRequest;
import com.ssafy.market.meta.dto.response.RegionListResponse;
import com.ssafy.market.meta.dto.response.RegionResponse;
import com.ssafy.market.meta.service.RegionService;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/regions")
@Profile("!bootstrap")
public class RegionController {

  private final RegionService regionService;

  public RegionController(RegionService regionService) {
    this.regionService = regionService;
  }

  @GetMapping
  public RegionListResponse getRegions(
      @RequestParam(name = "parent_id", required = false) String parentId) {
    return regionService.getRegions(parentId);
  }

  @PostMapping("/resolve")
  public RegionResponse resolveRegion(@RequestBody RegionResolveRequest request) {
    return regionService.resolveRegion(request);
  }
}
