package com.ssafy.market.file.controller;

import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.MemberAuthWebConfig;
import com.ssafy.market.auth.security.MemberJwtService;
import com.ssafy.market.auth.security.MemberRoleMapper;
import com.ssafy.market.auth.security.SignedCsrfService;
import com.ssafy.market.common.config.WebCommonConfig;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.GlobalExceptionHandler;
import com.ssafy.market.common.response.ApiResponseWrappingAdvice;
import com.ssafy.market.common.web.RequestTrackingFilter;
import com.ssafy.market.file.domain.FileInsertCommand;
import com.ssafy.market.file.domain.StoredFileRecord;
import com.ssafy.market.file.error.FileErrorCode;
import com.ssafy.market.file.mapper.FileMapper;
import com.ssafy.market.file.service.FileService;
import com.ssafy.market.file.service.ImageBinaryValidator;
import com.ssafy.market.file.service.OrderSnapshotFileReferenceMatcher;
import com.ssafy.market.file.storage.FileStorage;
import jakarta.servlet.http.Cookie;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = FileController.class)
@Import({
  WebCommonConfig.class,
  MemberAuthInterceptor.class,
  MemberAuthWebConfig.class,
  RequestTrackingFilter.class,
  ApiResponseWrappingAdvice.class,
  GlobalExceptionHandler.class,
  ImageBinaryValidator.class,
  OrderSnapshotFileReferenceMatcher.class,
  FileService.class
})
class FileControllerMockMvcTest {

  private static final String ALLOWED_ORIGIN = "http://127.0.0.1:5173";
  private static final String UTC_MICROS_REGEX =
      "^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{6}Z$";
  private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 12, 22, 1, 0, 0);

  @Autowired private MockMvc mockMvc;

  @MockitoBean private MemberJwtService memberJwtService;
  @MockitoBean private MemberRoleMapper memberRoleMapper;
  @MockitoBean private SignedCsrfService signedCsrfService;
  @MockitoBean private FileMapper fileMapper;
  @MockitoBean private FileStorage fileStorage;

  @Test
  void uploadValidatesAuthRolePurposeBinarySizeAndStorageErrors() throws Exception {
    byte[] jpeg = sampleImage("jpg");
    byte[] png = sampleImage("png");

    // 1. Unauthenticated -> 401
    MockMultipartFile jpegPart = new MockMultipartFile("file", "a.jpg", "image/jpeg", jpeg);
    mockMvc
        .perform(multipart("/api/v1/files").file(jpegPart).param("purpose", "TRADE_IMAGE"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));

    // 2. MEMBER + TRADE_IMAGE -> 201 FileRef
    stubAuth("member-tok", 10L, "MEMBER");
    doAnswer(
            invocation -> {
              FileInsertCommand cmd = invocation.getArgument(0);
              cmd.setId(501L);
              return null;
            })
        .when(fileMapper)
        .insertFile(any(FileInsertCommand.class));
    when(fileMapper.findById(501L))
        .thenReturn(
            Optional.of(
                new StoredFileRecord(
                    501L,
                    10L,
                    "TRADE_IMAGE",
                    "2026/12/22/501.jpg",
                    "image/jpeg",
                    jpeg.length,
                    CREATED_AT)));

    mockMvc
        .perform(
            multipart("/api/v1/files")
                .file(jpegPart)
                .param("purpose", "TRADE_IMAGE")
                .header("Origin", ALLOWED_ORIGIN)
                .header("X-CSRF-Token", "csrf-ok")
                .cookie(new Cookie("wm_auth", "member-tok"), new Cookie("wm_csrf", "csrf-ok")))
        .andExpect(status().isCreated())
        .andExpect(header().string("Location", "/api/v1/files/501/content"))
        .andExpect(jsonPath("$.data.id").value("501"))
        .andExpect(jsonPath("$.data.purpose").value("TRADE_IMAGE"))
        .andExpect(jsonPath("$.data.mime_type").value("image/jpeg"))
        .andExpect(jsonPath("$.data.byte_size").value(jpeg.length))
        .andExpect(jsonPath("$.data.content_url").value("/api/v1/files/501/content"))
        .andExpect(jsonPath("$.data.created_at").value(matchesPattern(UTC_MICROS_REGEX)))
        .andExpect(jsonPath("$.meta.request_id").isNotEmpty());

    // 3. MEMBER + PRODUCT_GALLERY -> 403 FILE_ACCESS_DENIED
    mockMvc
        .perform(
            multipart("/api/v1/files")
                .file(jpegPart)
                .param("purpose", "PRODUCT_GALLERY")
                .header("Origin", ALLOWED_ORIGIN)
                .header("X-CSRF-Token", "csrf-ok")
                .cookie(new Cookie("wm_auth", "member-tok"), new Cookie("wm_csrf", "csrf-ok")))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FILE_ACCESS_DENIED"));

    // 4. SELLER + PRODUCT_GALLERY + PNG -> 201
    stubAuth("seller-tok", 20L, "SELLER");
    MockMultipartFile pngPart = new MockMultipartFile("file", "b.png", "image/png", png);
    doAnswer(
            invocation -> {
              FileInsertCommand cmd = invocation.getArgument(0);
              cmd.setId(502L);
              return null;
            })
        .when(fileMapper)
        .insertFile(any(FileInsertCommand.class));
    when(fileMapper.findById(502L))
        .thenReturn(
            Optional.of(
                new StoredFileRecord(
                    502L,
                    20L,
                    "PRODUCT_GALLERY",
                    "2026/12/22/502.png",
                    "image/png",
                    png.length,
                    CREATED_AT)));

    mockMvc
        .perform(
            multipart("/api/v1/files")
                .file(pngPart)
                .param("purpose", "PRODUCT_GALLERY")
                .header("Origin", ALLOWED_ORIGIN)
                .header("X-CSRF-Token", "csrf-ok")
                .cookie(new Cookie("wm_auth", "seller-tok"), new Cookie("wm_csrf", "csrf-ok")))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.data.id").value("502"))
        .andExpect(jsonPath("$.data.mime_type").value("image/png"));

    // 5. Spoofed media type -> 415 UNSUPPORTED_MEDIA_TYPE
    MockMultipartFile spoofed =
        new MockMultipartFile(
            "file", "fake.jpg", "image/jpeg", "plain text".getBytes(StandardCharsets.UTF_8));
    mockMvc
        .perform(
            multipart("/api/v1/files")
                .file(spoofed)
                .param("purpose", "PRODUCT_BODY")
                .header("Origin", ALLOWED_ORIGIN)
                .header("X-CSRF-Token", "csrf-ok")
                .cookie(new Cookie("wm_auth", "seller-tok"), new Cookie("wm_csrf", "csrf-ok")))
        .andExpect(status().isUnsupportedMediaType())
        .andExpect(jsonPath("$.error.code").value("UNSUPPORTED_MEDIA_TYPE"));

    // 6. Over 5MiB -> 413 FILE_TOO_LARGE
    byte[] oversized = Arrays.copyOf(png, (int) ImageBinaryValidator.MAX_FILE_BYTES + 1);
    MockMultipartFile largePart = new MockMultipartFile("file", "big.png", "image/png", oversized);
    mockMvc
        .perform(
            multipart("/api/v1/files")
                .file(largePart)
                .param("purpose", "PRODUCT_GALLERY")
                .header("Origin", ALLOWED_ORIGIN)
                .header("X-CSRF-Token", "csrf-ok")
                .cookie(new Cookie("wm_auth", "seller-tok"), new Cookie("wm_csrf", "csrf-ok")))
        .andExpect(status().isContentTooLarge())
        .andExpect(jsonPath("$.error.code").value("FILE_TOO_LARGE"));

    // 7. Storage unavailable -> 503 FILE_STORAGE_UNAVAILABLE
    doThrow(new ApiException(FileErrorCode.FILE_STORAGE_UNAVAILABLE))
        .when(fileStorage)
        .save(anyString(), any(byte[].class));
    mockMvc
        .perform(
            multipart("/api/v1/files")
                .file(pngPart)
                .param("purpose", "PRODUCT_GALLERY")
                .header("Origin", ALLOWED_ORIGIN)
                .header("X-CSRF-Token", "csrf-ok")
                .cookie(new Cookie("wm_auth", "seller-tok"), new Cookie("wm_csrf", "csrf-ok")))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.error.code").value("FILE_STORAGE_UNAVAILABLE"));
  }

  @Test
  void getContentReturnsRawBinaryAndEnforcesReferencePermissions() throws Exception {
    byte[] jpeg = sampleImage("jpg");
    StoredFileRecord record =
        new StoredFileRecord(
            501L,
            20L,
            "PRODUCT_GALLERY",
            "2026/12/22/501.jpg",
            "image/jpeg",
            jpeg.length,
            CREATED_AT);
    when(fileMapper.findById(501L)).thenReturn(Optional.of(record));
    when(fileStorage.load("2026/12/22/501.jpg")).thenReturn(jpeg);

    // 1. Public attachment -> anonymous 200 raw binary (no JSON wrapper)
    when(fileMapper.existsPublicTradePostImage(501L)).thenReturn(false);
    when(fileMapper.existsPublicProductImage(501L)).thenReturn(true);
    mockMvc
        .perform(get("/api/v1/files/501/content"))
        .andExpect(status().isOk())
        .andExpect(content().contentType("image/jpeg"))
        .andExpect(header().string("X-Content-Type-Options", "nosniff"))
        .andExpect(header().string("Cache-Control", "public, max-age=60"))
        .andExpect(content().bytes(jpeg));

    // 2. Private/deleted post image -> anonymous 401 UNAUTHENTICATED
    when(fileMapper.existsPublicProductImage(501L)).thenReturn(false);
    mockMvc
        .perform(get("/api/v1/files/501/content"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));

    // 3. Private image -> non-owner without order reference -> 404 FILE_NOT_FOUND
    stubAuth("other-tok", 30L, "MEMBER");
    when(fileMapper.findBuyerOrderSnapshotCandidates(30L, "%501%")).thenReturn(List.of());
    mockMvc
        .perform(get("/api/v1/files/501/content").cookie(new Cookie("wm_auth", "other-tok")))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error.code").value("FILE_NOT_FOUND"));

    // 4. Private image -> owner -> 200 raw binary with no-store
    stubAuth("owner-tok", 20L, "SELLER");
    mockMvc
        .perform(get("/api/v1/files/501/content").cookie(new Cookie("wm_auth", "owner-tok")))
        .andExpect(status().isOk())
        .andExpect(content().contentType("image/jpeg"))
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(content().bytes(jpeg));

    // 5. Private image -> buyer with preserved order snapshot reference -> 200 raw binary
    stubAuth("buyer-tok", 10L, "MEMBER");
    when(fileMapper.findBuyerOrderSnapshotCandidates(10L, "%501%"))
        .thenReturn(
            List.of(
                "{\"gallery\":[{\"id\":\"501\",\"content_url\":\"/api/v1/files/501/content\"}]}"));
    mockMvc
        .perform(get("/api/v1/files/501/content").cookie(new Cookie("wm_auth", "buyer-tok")))
        .andExpect(status().isOk())
        .andExpect(content().contentType("image/jpeg"))
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(content().bytes(jpeg));
  }

  private void stubAuth(String token, long memberId, String role) {
    when(memberJwtService.verify(token)).thenReturn(memberId);
    when(memberRoleMapper.findCurrentRole(memberId)).thenReturn(Optional.of(role));
    when(signedCsrfService.verify(token, "csrf-ok", "csrf-ok")).thenReturn(true);
  }

  private static byte[] sampleImage(String format) throws Exception {
    BufferedImage image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
    image.setRGB(0, 0, 0x112233);
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ImageIO.write(image, format, out);
    return out.toByteArray();
  }
}
