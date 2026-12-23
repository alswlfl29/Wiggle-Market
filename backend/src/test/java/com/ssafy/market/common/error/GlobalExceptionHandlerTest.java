package com.ssafy.market.common.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;

class GlobalExceptionHandlerTest {

  private final GlobalExceptionHandler handler =
      new GlobalExceptionHandler(
          Clock.fixed(Instant.parse("2026-12-23T02:00:00Z"), ZoneOffset.UTC));

  @Test
  void handleAsyncDisconnectIgnoresAsyncRequestNotUsableExceptionWithoutWritingBody() {
    MockHttpServletRequest request =
        new MockHttpServletRequest("GET", "/api/v1/conversations/23/stream");

    assertThatCode(() ->
            handler.handleAsyncDisconnect(
                new AsyncRequestNotUsableException("Response not usable after response errors."),
                request))
        .doesNotThrowAnyException();
  }

  @Test
  void handleAsyncDisconnectIgnoresAsyncRequestTimeoutExceptionWithoutWritingBody() {
    MockHttpServletRequest request =
        new MockHttpServletRequest("GET", "/api/v1/conversations/23/stream");

    assertThatCode(() -> handler.handleAsyncDisconnect(new AsyncRequestTimeoutException(), request))
        .doesNotThrowAnyException();
  }

  @Test
  void handleUnexpectedExceptionStillReturnsInternalServerError() {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/conversations");

    ResponseEntity<ApiErrorResponse> response =
        handler.handleUnexpectedException(new RuntimeException("boom"), request);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    assertThat(response.getBody()).isNotNull();
    assertThat(response.getBody().error().code()).isEqualTo(CommonErrorCode.INTERNAL_ERROR.code());
  }
}
