package com.ssafy.market.common.logging;

import ch.qos.logback.classic.pattern.ThrowableProxyConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;

public class MaskingThrowableProxyConverter extends ThrowableProxyConverter {

  @Override
  public String convert(ILoggingEvent event) {
    return SensitiveDataMasker.mask(super.convert(event));
  }
}
