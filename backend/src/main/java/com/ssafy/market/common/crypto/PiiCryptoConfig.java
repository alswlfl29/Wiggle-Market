package com.ssafy.market.common.crypto;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(PiiEncryptionProperties.class)
public class PiiCryptoConfig {

  @Bean
  public PiiCipher piiCipher(PiiEncryptionProperties properties) {
    return new AesGcmPiiCipher(properties.getEncryptionKey(), properties.isRequireKeyOnStartup());
  }
}
