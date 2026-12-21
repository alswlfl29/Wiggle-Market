package com.ssafy.market.message.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** Explicit opt-in read-only MyBatis XML/SQL verification against local MySQL 8.4. */
@SpringBootTest(
    properties = {
      "app.security.pii.require-key-on-startup=false",
      "app.security.jwt.signing-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="
    })
@ActiveProfiles("db")
@Transactional(readOnly = true)
class ConversationMapperReadOnlyIT {

  @Autowired private ConversationMapper conversationMapper;

  @Test
  void executesConversationReadOnlyQueriesOnRealMySql() {
    assertThat(conversationMapper.findTradePostContext(0L)).isEmpty();
    assertThat(conversationMapper.findConversationIdByPostAndRequester(0L, 0L)).isEmpty();
    assertThat(conversationMapper.findConversationDetail(0L, 0L)).isEmpty();
    assertThat(conversationMapper.findConversationsByAuthor(0L, null, "%테스트%", 21, 0)).isNotNull();
    assertThat(conversationMapper.findConversationsByAuthor(0L, 0L, null, 21, 0)).isNotNull();
    assertThat(conversationMapper.findConversationsByRequester(0L, null, "%테스트%", 21, 0))
        .isNotNull();
    assertThat(conversationMapper.findCurrentReservationByPostId(0L)).isEmpty();
  }
}
