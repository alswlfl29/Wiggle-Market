package com.ssafy.market.message.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Map;
import org.apache.ibatis.executor.parameter.ParameterHandler;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** Opt-in MySQL read and synthetic CTE semantics checks. Does not insert, update or delete data. */
@SpringBootTest(
    properties = {
      "app.security.pii.require-key-on-startup=false",
      "app.security.jwt.signing-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="
    })
@ActiveProfiles("db")
@Transactional(readOnly = true)
class MessageMapperReadOnlyIT {
  @Autowired private MessageMapper mapper;
  @Autowired private SqlSessionFactory sessions;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void readsEmptyIdentifiersWithoutWritingData() {
    assertThat(mapper.findParticipantAuthorId(0, 0)).isEmpty();
    assertThat(mapper.findConversation(0)).isEmpty();
    assertThat(mapper.findMessage(0)).isEmpty();
    assertThat(mapper.findBySenderAndRequest(0, "00000000-0000-0000-0000-000000000000")).isEmpty();
    assertThat(mapper.findMessages(0, null, null, 51)).isEmpty();
    assertThat(mapper.countNewMessages(0, 0, 0)).isZero();
  }

  @Test
  void actualCountSqlExcludesOwnMessagesAndSystemAndRespectsSeenBoundary() {
    String cte =
        """
        WITH messages AS (
          SELECT 0 AS conversation_id, 'USER' AS kind, -1 AS sender_id, 1 AS sequence_no
          UNION ALL SELECT 0, 'USER', -2, 2
          UNION ALL SELECT 0, 'SYSTEM', NULL, 3
          UNION ALL SELECT 0, 'USER', -1, 4
          UNION ALL SELECT 1, 'USER', -2, 5
        )
        """;
    assertThat(
            scalar(
                "countNewMessages",
                Map.of("conversationId", 0L, "memberId", -1L, "seenSequence", 0L),
                cte))
        .isEqualTo(1);
    assertThat(
            scalar(
                "countNewMessages",
                Map.of("conversationId", 0L, "memberId", -1L, "seenSequence", 2L),
                cte))
        .isZero();
    assertThat(
            scalar(
                "countNewMessages",
                Map.of("conversationId", 0L, "memberId", -2L, "seenSequence", 1L),
                cte))
        .isEqualTo(1);
  }

  private long scalar(String method, Map<String, Object> params, String prefix) {
    return jdbc.execute(
        (ConnectionCallback<Long>)
            connection -> {
              MappedStatement statement =
                  sessions
                      .getConfiguration()
                      .getMappedStatement(MessageMapper.class.getName() + "." + method);
              BoundSql sql = statement.getBoundSql(params);
              try (PreparedStatement prepared =
                  connection.prepareStatement(prefix + sql.getSql())) {
                ParameterHandler handler =
                    sessions.getConfiguration().newParameterHandler(statement, params, sql);
                handler.setParameters(prepared);
                try (ResultSet result = prepared.executeQuery()) {
                  result.next();
                  return result.getLong(1);
                }
              }
            });
  }
}
