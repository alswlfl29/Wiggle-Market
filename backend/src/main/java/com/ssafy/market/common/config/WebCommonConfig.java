package com.ssafy.market.common.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.HandlerTypePredicate;
import org.springframework.web.servlet.config.annotation.PathMatchConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebCommonConfig implements WebMvcConfigurer {

  public static final String API_V1_PREFIX = "/api/v1";
  private static final String BASE_PACKAGE = "com.ssafy.market";

  @Bean
  public Clock utcClock() {
    return Clock.systemUTC();
  }

  @Override
  public void configurePathMatch(PathMatchConfigurer configurer) {
    configurer.addPathPrefix(
        API_V1_PREFIX,
        HandlerTypePredicate.forBasePackage(BASE_PACKAGE)
            .and(HandlerTypePredicate.forAnnotation(RestController.class)));
  }
}
