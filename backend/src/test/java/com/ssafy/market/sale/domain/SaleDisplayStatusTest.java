package com.ssafy.market.sale.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class SaleDisplayStatusTest {

  private static final Instant STARTS = Instant.parse("2026-12-21T01:00:00Z");
  private static final Instant ENDS = Instant.parse("2026-12-21T09:00:00Z");

  @Test
  void followsExactPriorityRestrictedEndedScheduledSoldOutOnSale() {
    assertThat(SaleDisplayStatus.resolve(true, STARTS, ENDS, 0, ENDS.plusSeconds(1)))
        .isEqualTo(SaleDisplayStatus.RESTRICTED);
    assertThat(SaleDisplayStatus.resolve(true, STARTS, ENDS, 10, STARTS.minusSeconds(1)))
        .isEqualTo(SaleDisplayStatus.RESTRICTED);

    assertThat(SaleDisplayStatus.resolve(false, STARTS, ENDS, 0, ENDS))
        .isEqualTo(SaleDisplayStatus.ENDED);
    assertThat(SaleDisplayStatus.resolve(false, STARTS, ENDS, 10, ENDS.plusSeconds(1)))
        .isEqualTo(SaleDisplayStatus.ENDED);

    assertThat(SaleDisplayStatus.resolve(false, STARTS, ENDS, 0, STARTS.minusNanos(1)))
        .isEqualTo(SaleDisplayStatus.SCHEDULED);

    assertThat(SaleDisplayStatus.resolve(false, STARTS, ENDS, 0, STARTS))
        .isEqualTo(SaleDisplayStatus.SOLD_OUT);
    assertThat(SaleDisplayStatus.resolve(false, STARTS, ENDS, 1, STARTS))
        .isEqualTo(SaleDisplayStatus.ON_SALE);
    assertThat(SaleDisplayStatus.resolve(false, STARTS, ENDS, 1, ENDS.minusNanos(1)))
        .isEqualTo(SaleDisplayStatus.ON_SALE);
  }
}
