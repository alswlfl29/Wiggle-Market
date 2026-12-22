package com.ssafy.market.auth.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.HashMap;
import java.util.Map;
import javax.sql.DataSource;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** SELECT/EXPLAIN only. 회원·거래글을 수정하지 않으며 기본 verify에서는 실행하지 않는다. */
@SpringBootTest(
    properties = {
      "app.security.pii.require-key-on-startup=false",
      "app.security.jwt.signing-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
      "app.order.expiration.enabled=false"
    })
@ActiveProfiles("db")
@Transactional(readOnly = true)
class MemberProfileMapperReadOnlyIT {
  @Autowired AuthMemberMapper mapper;
  @Autowired SqlSessionFactory sessions;
  @Autowired DataSource dataSource;

  @Test
  void readsDuplicateCheckAndExplainsEveryPartialUpdateWithoutWriting() throws Exception {
    assertThat(mapper.existsByNicknameExcludingMember("", 0L)).isFalse();
    explain("새이름", null);
    explain(null, "역삼동");
    explain("새이름", "역삼동");
  }

  private void explain(String nickname, String region) throws Exception {
    Map<String, Object> params = new HashMap<>();
    params.put("memberId", 0L);
    params.put("nickname", nickname);
    params.put("region", region);
    MappedStatement statement =
        sessions
            .getConfiguration()
            .getMappedStatement(AuthMemberMapper.class.getName() + ".updateProfile");
    BoundSql sql = statement.getBoundSql(params);
    try (Connection connection = dataSource.getConnection();
        PreparedStatement query = connection.prepareStatement("EXPLAIN " + sql.getSql())) {
      sessions.getConfiguration().newParameterHandler(statement, params, sql).setParameters(query);
      try (var result = query.executeQuery()) {
        assertThat(result.next()).isTrue();
      }
    }
  }
}
