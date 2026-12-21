package com.ssafy.market.common.crypto;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.security.pii")
public class PiiEncryptionProperties {

  private String encryptionKey;
  private boolean requireKeyOnStartup = true;

  public String getEncryptionKey() {
    return encryptionKey;
  }

  public void setEncryptionKey(String encryptionKey) {
    this.encryptionKey = encryptionKey;
  }

  public boolean isRequireKeyOnStartup() {
    return requireKeyOnStartup;
  }

  public void setRequireKeyOnStartup(boolean requireKeyOnStartup) {
    this.requireKeyOnStartup = requireKeyOnStartup;
  }

  @Override
  public String toString() {
    return "PiiEncryptionProperties{encryptionKey=[REDACTED], requireKeyOnStartup="
        + requireKeyOnStartup
        + "}";
  }
}
