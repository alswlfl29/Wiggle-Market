package com.ssafy.market.sale.mapper;

import static org.assertj.core.api.Assertions.assertThat;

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
class PublicSaleDetailMapperReadOnlyIT {

  @Autowired private PublicSaleDetailMapper publicSaleDetailMapper;

  @Test
  void executesPublicSaleDetailReadOnlyQueriesOnRealMySql() {
    assertThat(publicSaleDetailMapper.findSaleDetailById(0L)).isEmpty();
    assertThat(publicSaleDetailMapper.findProductGalleryImages(0L)).isEmpty();
    assertThat(publicSaleDetailMapper.findProductChecks(0L)).isEmpty();
    assertThat(publicSaleDetailMapper.findMemberSaleUsage(0L, 0L)).isEmpty();
    assertThat(publicSaleDetailMapper.findPendingOrderIds(0L, 0L)).isEmpty();
  }
}
