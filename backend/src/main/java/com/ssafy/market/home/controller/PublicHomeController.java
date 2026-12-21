package com.ssafy.market.home.controller;

import com.ssafy.market.auth.security.PublicApi;
import com.ssafy.market.home.dto.response.HomeResponse;
import com.ssafy.market.home.service.PublicHomeQueryService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/home")
@Profile("!bootstrap")
@PublicApi
@RequiredArgsConstructor
public class PublicHomeController {

  private static final String AUTH_COOKIE = "wm_auth";

  private final PublicHomeQueryService publicHomeQueryService;

  @GetMapping
  public HomeResponse getHome(
      @RequestParam(name = "region_id", required = false) String regionId,
      @RequestParam(name = "category_id", required = false) String categoryId,
      HttpServletRequest request) {
    return publicHomeQueryService.getHome(regionId, categoryId, singleAuthCookie(request));
  }

  private String singleAuthCookie(HttpServletRequest request) {
    Cookie[] cookies = request.getCookies();
    if (cookies == null) {
      return null;
    }
    String found = null;
    for (Cookie cookie : cookies) {
      if (AUTH_COOKIE.equals(cookie.getName())) {
        if (found != null) {
          return null;
        }
        found = cookie.getValue();
      }
    }
    return found;
  }
}
