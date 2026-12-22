package com.ssafy.market.file.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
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
class FileMapperReadOnlyIT {

  @Autowired private FileMapper fileMapper;

  @Test
  void executesFileReadOnlyQueriesOnRealMySql() {
    assertThat(fileMapper.findById(0L)).isEmpty();
    assertThat(fileMapper.findByIds(List.of(0L))).isEmpty();
    assertThat(fileMapper.existsPublicTradePostImage(0L)).isFalse();
    assertThat(fileMapper.existsPublicProductImage(0L)).isFalse();
    assertThat(fileMapper.findBuyerOrderSnapshotCandidates(0L, "%0%")).isEmpty();
  }
}
