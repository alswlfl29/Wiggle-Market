package com.ssafy.market.product.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.market.product.domain.ProductInsertCommand;
import com.ssafy.market.product.domain.SaleInsertCommand;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.LocalDateTime;
import java.util.Map;
import javax.sql.DataSource;
import org.apache.ibatis.executor.parameter.ParameterHandler;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** Explicit local MySQL SELECT/EXPLAIN only; no insert, update, delete or schema changes. */
@SpringBootTest(
    properties = {
      "app.security.pii.require-key-on-startup=false",
      "app.security.jwt.signing-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
      "app.order.expiration.enabled=false"
    })
@ActiveProfiles("db")
@Transactional(readOnly = true)
class ProductRegistrationMapperReadOnlyIT {
  @Autowired private ProductRegistrationMapper mapper;
  @Autowired private SqlSessionFactory sessions;
  @Autowired private DataSource dataSource;

  @Test
  void readsEditStateAndExplainsLockingAndWriteSqlWithoutChangingData() throws Exception {
    assertThat(mapper.findProductForEdit(0L, false)).isEmpty();
    assertThat(mapper.findSaleForEdit(0L, false)).isEmpty();
    assertThat(mapper.findOrderForEdit(0L, false)).isEmpty();
    explain("findProductForEdit", Map.of("productId", 0L, "lock", true));
    explain("findSaleForEdit", Map.of("saleId", 0L, "lock", true));
    explain("findOrderForEdit", Map.of("saleId", 0L, "lock", true));
    LocalDateTime now = LocalDateTime.of(2026, 12, 22, 0, 0);
    ProductInsertCommand product =
        new ProductInsertCommand(
            0,
            0,
            "SQL check",
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            "{}",
            "{}",
            "quality",
            "{\"type\":\"doc\",\"content\":[]}",
            "NONE",
            null);
    product.setId(0L);
    SaleInsertCommand sale =
        new SaleInsertCommand(
            0, 0, "SQL check", 0, 0, 0, 0, now.plusDays(1), now.plusDays(2), 0, "dispatch");
    sale.setId(0L);
    explain("updateProduct", Map.of("product", product, "version", 1, "now", now));
    explain("updateSale", Map.of("sale", sale, "version", 1, "now", now));
    for (String id :
        new String[] {
          "deleteProductImages", "deleteProductDescriptionImages", "deleteProductChecks"
        }) {
      explain(id, Map.of("productId", 0L));
    }
  }

  private void explain(String id, Map<String, Object> params) throws Exception {
    MappedStatement statement =
        sessions
            .getConfiguration()
            .getMappedStatement(ProductRegistrationMapper.class.getName() + "." + id);
    BoundSql sql = statement.getBoundSql(params);
    ParameterHandler parameters =
        sessions.getConfiguration().newParameterHandler(statement, params, sql);
    try (Connection connection = dataSource.getConnection();
        PreparedStatement query = connection.prepareStatement("EXPLAIN " + sql.getSql())) {
      parameters.setParameters(query);
      try (var result = query.executeQuery()) {
        assertThat(result.next()).isTrue();
      }
    }
  }
}
