package com.ssafy.market;

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** Explicit opt-in check: uses local .env or DB_URL, DB_USERNAME and DB_PASSWORD. */
@SpringBootTest(properties = "app.security.pii.require-key-on-startup=false")
@ActiveProfiles("db")
class MySqlConnectionIT {
  @Autowired SqlSessionFactory sqlSessionFactory;

  @Test
  void executesReadOnlyQueryThroughMyBatisOnRealMySql() throws Exception {
    sqlSessionFactory.getConfiguration().addMapper(ConnectionProbe.class);
    try (var session = sqlSessionFactory.openSession()) {
      var connection = session.getConnection();
      connection.setReadOnly(true);
      assertThat(connection.getMetaData().getDatabaseProductName()).isEqualTo("MySQL");
      assertThat(connection.getCatalog()).isEqualTo("wiggle_market");
      assertThat(session.getMapper(ConnectionProbe.class).selectOne()).isEqualTo(1);
    }
  }

  public interface ConnectionProbe {
    @Select("SELECT 1")
    int selectOne();
  }
}
