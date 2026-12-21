package com.ssafy.market.auth.oauth;

public class NaverOAuthException extends RuntimeException {

  private final String failureCode;

  public NaverOAuthException(String failureCode) {
    super(failureCode);
    this.failureCode = failureCode;
  }

  public NaverOAuthException(String failureCode, Throwable cause) {
    super(failureCode, cause);
    this.failureCode = failureCode;
  }

  public String failureCode() {
    return failureCode;
  }
}
