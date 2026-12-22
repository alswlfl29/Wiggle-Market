package com.ssafy.market.file.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.common.dto.FileSummaryResponse;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.file.domain.FileInsertCommand;
import com.ssafy.market.file.domain.StoredFileRecord;
import com.ssafy.market.file.error.FileErrorCode;
import com.ssafy.market.file.mapper.FileMapper;
import com.ssafy.market.file.storage.FileStorage;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class FileServiceTest {

  private static final Clock FIXED_CLOCK =
      Clock.fixed(Instant.parse("2026-12-22T01:00:00Z"), ZoneOffset.UTC);
  private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 12, 22, 1, 0, 0);

  @Mock private FileMapper fileMapper;
  @Mock private FileStorage fileStorage;

  private FileService fileService;

  @BeforeEach
  void setUp() {
    fileService =
        new FileService(
            fileMapper,
            fileStorage,
            new ImageBinaryValidator(),
            new OrderSnapshotFileReferenceMatcher(JsonMapper.builder().build()),
            FIXED_CLOCK);
  }

  @Test
  void enforcesRolePurposeMappingOnUpload() throws Exception {
    byte[] jpeg = ImageBinaryValidatorTest.createSampleImage("jpg");
    MockMultipartFile file = new MockMultipartFile("file", "item.jpg", "image/jpeg", jpeg);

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
                    "2026/12/22/a.jpg",
                    "image/jpeg",
                    jpeg.length,
                    CREATED_AT)));

    FileSummaryResponse memberUpload =
        fileService.upload(new AuthenticatedMember(10L, MemberRole.MEMBER), file, "TRADE_IMAGE");
    assertThat(memberUpload.id()).isEqualTo("501");
    assertThat(memberUpload.purpose()).isEqualTo("TRADE_IMAGE");
    assertThat(memberUpload.contentUrl()).isEqualTo("/api/v1/files/501/content");

    assertThatThrownBy(() ->
            fileService.upload(
                new AuthenticatedMember(10L, MemberRole.MEMBER), file, "PRODUCT_GALLERY"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.FILE_ACCESS_DENIED);

    assertThatThrownBy(() ->
            fileService.upload(
                new AuthenticatedMember(20L, MemberRole.SELLER), file, "TRADE_IMAGE"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.FILE_ACCESS_DENIED);

    assertThatThrownBy(() ->
            fileService.upload(new AuthenticatedMember(99L, MemberRole.ADMIN), file, "TRADE_IMAGE"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.FORBIDDEN);
  }

  @Test
  void cleansUpStoredFileWhenDatabaseInsertFails() throws Exception {
    byte[] png = ImageBinaryValidatorTest.createSampleImage("png");
    MockMultipartFile file = new MockMultipartFile("file", "item.png", "image/png", png);
    doThrow(new IllegalStateException("db down"))
        .when(fileMapper)
        .insertFile(any(FileInsertCommand.class));

    assertThatThrownBy(() ->
            fileService.upload(
                new AuthenticatedMember(20L, MemberRole.SELLER), file, "PRODUCT_BODY"))
        .isInstanceOf(IllegalStateException.class);

    verify(fileStorage).deleteQuietly(anyString());
  }

  @Test
  void distinguishesPublicPrivateDeletedAndPreservedOrderReferences() {
    byte[] payload = new byte[] {10, 20, 30};
    StoredFileRecord record =
        new StoredFileRecord(
            501L,
            20L,
            "PRODUCT_GALLERY",
            "2026/12/22/f.jpg",
            "image/jpeg",
            payload.length,
            CREATED_AT);
    when(fileMapper.findById(501L)).thenReturn(Optional.of(record));
    when(fileStorage.load("2026/12/22/f.jpg")).thenReturn(payload);

    // 1. Public trade post image: anonymous allowed
    when(fileMapper.existsPublicTradePostImage(501L)).thenReturn(true);
    FileContentResult publicResult = fileService.getContent("501", null);
    assertThat(publicResult.publicAttachment()).isTrue();
    assertThat(publicResult.bytes()).isEqualTo(payload);

    // 2. Deleted trade post or unattached file: anonymous -> 401, other user -> 404, owner -> 200
    when(fileMapper.existsPublicTradePostImage(501L)).thenReturn(false);
    when(fileMapper.existsPublicProductImage(501L)).thenReturn(false);

    assertThatThrownBy(() -> fileService.getContent("501", null))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.UNAUTHENTICATED);

    FileContentResult ownerResult =
        fileService.getContent("501", new AuthenticatedMember(20L, MemberRole.SELLER));
    assertThat(ownerResult.publicAttachment()).isFalse();
    assertThat(ownerResult.bytes()).isEqualTo(payload);

    when(fileMapper.findBuyerOrderSnapshotCandidates(10L, "%501%")).thenReturn(List.of());
    assertThatThrownBy(
            () -> fileService.getContent("501", new AuthenticatedMember(10L, MemberRole.MEMBER)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(FileErrorCode.FILE_NOT_FOUND);

    // 3. Preserved buyer order snapshot reference -> allowed for buyer, denied for non-buyer
    String snapshotJson =
        """
        {
          "name": "보존된 상품",
          "gallery": [
            { "id": "501", "content_url": "/api/v1/files/501/content" }
          ]
        }
        """;
    when(fileMapper.findBuyerOrderSnapshotCandidates(10L, "%501%"))
        .thenReturn(List.of(snapshotJson));
    FileContentResult buyerResult =
        fileService.getContent("501", new AuthenticatedMember(10L, MemberRole.MEMBER));
    assertThat(buyerResult.publicAttachment()).isFalse();
    assertThat(buyerResult.bytes()).isEqualTo(payload);
  }

  @Test
  void rejectsInvalidFileIdFormat() {
    assertThatThrownBy(() -> fileService.getContent("0", null))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.INVALID_INPUT);

    assertThatThrownBy(() -> fileService.getContent("abc", null))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.INVALID_INPUT);
  }
}
