package com.ssafy.market.common.response;

import com.ssafy.market.common.error.ApiErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import org.springframework.core.MethodParameter;
import org.springframework.core.io.InputStreamSource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;
import tools.jackson.databind.json.JsonMapper;

@RestControllerAdvice
public class ApiResponseWrappingAdvice implements ResponseBodyAdvice<Object> {

  private static final String API_PATH_PREFIX = "/api/";

  private final Clock clock;
  private final JsonMapper jsonMapper;

  public ApiResponseWrappingAdvice(Clock clock, JsonMapper jsonMapper) {
    this.clock = clock;
    this.jsonMapper = jsonMapper;
  }

  @Override
  public boolean supports(
      MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
    Class<?> parameterType = returnType.getParameterType();
    return !ApiResponse.class.isAssignableFrom(parameterType)
        && !ApiErrorResponse.class.isAssignableFrom(parameterType)
        && !Resource.class.isAssignableFrom(parameterType)
        && !byte[].class.equals(parameterType)
        && !StreamingResponseBody.class.isAssignableFrom(parameterType)
        && !ResponseBodyEmitter.class.isAssignableFrom(parameterType);
  }

  @Override
  public Object beforeBodyWrite(
      Object body,
      MethodParameter returnType,
      MediaType selectedContentType,
      Class<? extends HttpMessageConverter<?>> selectedConverterType,
      ServerHttpRequest request,
      ServerHttpResponse response) {
    if (!isApiRequest(request)) {
      return body;
    }
    if (body instanceof ApiResponse<?> || body instanceof ApiErrorResponse) {
      return body;
    }
    if (shouldBypassByStatus(response)) {
      return body;
    }
    if (body instanceof byte[] || body instanceof Resource || body instanceof InputStreamSource) {
      return body;
    }
    if (selectedContentType != null && !isJsonMediaType(selectedContentType)) {
      return body;
    }

    HttpServletRequest servletRequest =
        request instanceof ServletServerHttpRequest httpRequest
            ? httpRequest.getServletRequest()
            : null;
    ApiResponse<Object> wrapped = ApiResponse.of(body, ApiMeta.from(servletRequest, clock));

    if (StringHttpMessageConverter.class.isAssignableFrom(selectedConverterType)) {
      response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
      return jsonMapper.writeValueAsString(wrapped);
    }
    return wrapped;
  }

  private boolean isApiRequest(ServerHttpRequest request) {
    String path = request.getURI().getPath();
    return path != null && path.startsWith(API_PATH_PREFIX);
  }

  private boolean shouldBypassByStatus(ServerHttpResponse response) {
    if (response instanceof ServletServerHttpResponse servletResponse) {
      int status = servletResponse.getServletResponse().getStatus();
      if (status == HttpStatus.NO_CONTENT.value()) {
        return true;
      }
      if (status >= 300 && status < 400) {
        return true;
      }
    }
    return false;
  }

  private boolean isJsonMediaType(MediaType mediaType) {
    if (MediaType.APPLICATION_JSON.isCompatibleWith(mediaType)) {
      return true;
    }
    String subtype = mediaType.getSubtype();
    return subtype != null && subtype.endsWith("+json");
  }
}
