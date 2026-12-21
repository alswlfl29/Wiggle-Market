package com.ssafy.market.product.external;

@FunctionalInterface
public interface RetrySleeper {

  void sleep(long millis) throws InterruptedException;
}
