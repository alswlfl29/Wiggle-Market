package com.ssafy.market.trade.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.market.trade.domain.TradePerspective;
import com.ssafy.market.trade.domain.TradeReservationStatus;
import com.ssafy.market.trade.domain.TradeStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** Explicit opt-in read-only MyBatis XML/SQL verification against local MySQL 8.4. */
@SpringBootTest(
    properties = {
      "app.security.pii.encryption-key=",
      "app.security.pii.require-key-on-startup=false",
      "app.security.jwt.signing-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="
    })
@ActiveProfiles("db")
@Transactional(readOnly = true)
class TradeMapperReadOnlyIT {

  @Autowired private TradeDetailMapper tradeDetailMapper;
  @Autowired private MyTradeMapper myTradeMapper;

  @Test
  void executesTradeDetailAndMyTradeReadOnlyQueriesOnRealMySql() {
    assertThat(tradeDetailMapper.findPublicTradeDetailById(0L)).isEmpty();
    assertThat(tradeDetailMapper.findTradePostImages(0L)).isEmpty();
    assertThat(myTradeMapper.findMyTradePosts(0L, "%테스트%", TradeStatus.AVAILABLE, 21, 0L))
        .isEmpty();
    assertThat(
            myTradeMapper.findMyTradeHistories(
                0L, TradePerspective.AUTHOR, TradeReservationStatus.RESERVED, 21, 0L))
        .isEmpty();
    assertThat(myTradeMapper.findMyTradeHistories(0L, TradePerspective.PARTNER, null, 21, 0L))
        .isEmpty();
  }
}
