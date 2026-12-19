package com.ssafy.market.common.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class WebCommonConfig {

  @Bean
  public Clock utcClock() {
    return Clock.systemUTC();
  }
}
