package com.ssafy.market.auth.security;

public final class InvalidMemberTokenException extends RuntimeException {
  private final boolean expired;

  public InvalidMemberTokenException(boolean expired) {
    this.expired = expired;
  }

  public boolean expired() {
    return expired;
  }
}
