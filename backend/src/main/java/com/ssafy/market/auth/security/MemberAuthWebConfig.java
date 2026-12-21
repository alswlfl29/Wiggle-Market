package com.ssafy.market.auth.security;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@Profile("!bootstrap")
@RequiredArgsConstructor
public class MemberAuthWebConfig implements WebMvcConfigurer {
  private final MemberAuthInterceptor memberAuthInterceptor;

  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    registry.addInterceptor(memberAuthInterceptor).addPathPatterns("/api/v1/**");
  }
}
