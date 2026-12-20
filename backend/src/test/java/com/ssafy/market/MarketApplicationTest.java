package com.ssafy.market;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("bootstrap")
class MarketApplicationTest {
  @Autowired Environment environment;
  @Autowired ApplicationContext context;

  @Test
  void servesHealthWithoutClaimingDatabaseConnectivity() throws Exception {
    var port = environment.getRequiredProperty("local.server.port");
    var request =
        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/actuator/health")).build();
    try (var client = HttpClient.newHttpClient()) {
      var response = client.send(request, HttpResponse.BodyHandlers.ofString());
      assertThat(response.statusCode()).isEqualTo(200);
      assertThat(response.body()).contains("\"status\":\"UP\"");
    }
    assertThat(context.getBeansOfType(DataSource.class)).isEmpty();
  }

  @Test
  void servesOpenApiDocsAndSwaggerUi() throws Exception {
    var port = environment.getRequiredProperty("local.server.port");
    try (var client = HttpClient.newHttpClient()) {
      var docsRequest =
          HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/v3/api-docs")).build();
      var docsResponse = client.send(docsRequest, HttpResponse.BodyHandlers.ofString());
      assertThat(docsResponse.statusCode()).isEqualTo(200);
      assertThat(docsResponse.body()).contains("\"openapi\"").contains("꼬물장터 API");

      var uiRequest =
          HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/swagger-ui/index.html"))
              .build();
      var uiResponse = client.send(uiRequest, HttpResponse.BodyHandlers.ofString());
      assertThat(uiResponse.statusCode()).isEqualTo(200);
      assertThat(uiResponse.body()).contains("Swagger UI");
    }
  }
}
