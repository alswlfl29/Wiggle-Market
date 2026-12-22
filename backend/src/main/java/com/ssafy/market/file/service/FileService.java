package com.ssafy.market.file.service;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.common.dto.FileSummaryResponse;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.file.domain.FileInsertCommand;
import com.ssafy.market.file.domain.FilePurpose;
import com.ssafy.market.file.domain.StoredFileRecord;
import com.ssafy.market.file.error.FileErrorCode;
import com.ssafy.market.file.mapper.FileMapper;
import com.ssafy.market.file.storage.FileStorage;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
@Profile("!bootstrap")
@RequiredArgsConstructor
public class FileService {

  private static final Pattern POSITIVE_ID_PATTERN = Pattern.compile("^[1-9][0-9]*$");
  private static final DateTimeFormatter STORAGE_DATE_FORMATTER =
      DateTimeFormatter.ofPattern("yyyy/MM/dd");

  private final FileMapper fileMapper;
  private final FileStorage fileStorage;
  private final ImageBinaryValidator imageBinaryValidator;
  private final OrderSnapshotFileReferenceMatcher orderSnapshotFileReferenceMatcher;
  private final Clock clock;

  public FileSummaryResponse upload(
      AuthenticatedMember member, MultipartFile file, String rawPurpose) {
    if (member == null) {
      throw new ApiException(CommonErrorCode.UNAUTHENTICATED);
    }
    if (member.role() != MemberRole.MEMBER && member.role() != MemberRole.SELLER) {
      throw new ApiException(CommonErrorCode.FORBIDDEN);
    }

    FilePurpose purpose =
        FilePurpose.parse(rawPurpose)
            .orElseThrow(() ->
                new ApiException(
                    CommonErrorCode.INVALID_INPUT,
                    CommonErrorCode.INVALID_INPUT.defaultMessage(),
                    List.of(
                        new FieldErrorItem(
                            "purpose",
                            rawPurpose == null || rawPurpose.isBlank()
                                ? "REQUIRED"
                                : "INVALID_VALUE",
                            "허용된 파일 용도(TRADE_IMAGE, PRODUCT_GALLERY, PRODUCT_BODY)를 선택해 주세요."))));

    if (!purpose.isAllowedFor(member.role())) {
      throw new ApiException(
          CommonErrorCode.FILE_ACCESS_DENIED, "현재 계정 역할로는 선택한 용도의 이미지를 업로드할 수 없습니다.");
    }

    ImageBinaryValidator.ValidatedImage validated = imageBinaryValidator.validate(file);
    String storageKey = generateStorageKey(validated.extension());
    fileStorage.save(storageKey, validated.bytes());

    FileInsertCommand command =
        new FileInsertCommand(
            member.id(),
            purpose.name(),
            storageKey,
            validated.mimeType(),
            validated.bytes().length);
    try {
      fileMapper.insertFile(command);
    } catch (RuntimeException ex) {
      fileStorage.deleteQuietly(storageKey);
      throw ex;
    }

    Long fileId = command.getId();
    if (fileId == null) {
      fileStorage.deleteQuietly(storageKey);
      throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
    }

    StoredFileRecord persisted = fileMapper.findById(fileId).orElse(null);
    LocalDateTime createdAtUtc =
        persisted != null && persisted.createdAt() != null
            ? persisted.createdAt()
            : LocalDateTime.now(clock);

    return FileSummaryResponse.of(
        fileId,
        purpose.name(),
        validated.mimeType(),
        (long) validated.bytes().length,
        createdAtUtc);
  }

  public FileContentResult getContent(String rawFileId, AuthenticatedMember member) {
    long fileId = parsePositiveId(rawFileId);

    StoredFileRecord record =
        fileMapper
            .findById(fileId)
            .orElseThrow(() -> new ApiException(FileErrorCode.FILE_NOT_FOUND));

    boolean isPublic =
        fileMapper.existsPublicTradePostImage(fileId)
            || fileMapper.existsPublicProductImage(fileId);

    if (!isPublic) {
      if (member == null) {
        throw new ApiException(CommonErrorCode.UNAUTHENTICATED);
      }
      if (!canAccessPrivateFile(record, member)) {
        throw new ApiException(FileErrorCode.FILE_NOT_FOUND);
      }
    }

    byte[] bytes = fileStorage.load(record.storageKey());
    return new FileContentResult(bytes, record.mimeType(), bytes.length, isPublic);
  }

  private boolean canAccessPrivateFile(StoredFileRecord record, AuthenticatedMember member) {
    if (record.ownerId() == member.id()) {
      return true;
    }
    List<String> snapshotCandidates =
        fileMapper.findBuyerOrderSnapshotCandidates(member.id(), "%" + record.id() + "%");
    if (snapshotCandidates == null || snapshotCandidates.isEmpty()) {
      return false;
    }
    for (String snapshotJson : snapshotCandidates) {
      if (orderSnapshotFileReferenceMatcher.referencesFile(snapshotJson, record.id())) {
        return true;
      }
    }
    return false;
  }

  private long parsePositiveId(String rawId) {
    if (rawId == null || !POSITIVE_ID_PATTERN.matcher(rawId).matches()) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          CommonErrorCode.INVALID_INPUT.defaultMessage(),
          List.of(new FieldErrorItem("file_id", "INVALID_FORMAT", "올바른 파일 식별자가 아닙니다.")));
    }
    try {
      return Long.parseLong(rawId);
    } catch (NumberFormatException ex) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          CommonErrorCode.INVALID_INPUT.defaultMessage(),
          List.of(new FieldErrorItem("file_id", "INVALID_FORMAT", "올바른 파일 식별자가 아닙니다.")));
    }
  }

  private String generateStorageKey(String extension) {
    String datePrefix =
        STORAGE_DATE_FORMATTER.format(LocalDate.now(clock.withZone(ZoneOffset.UTC)));
    return datePrefix + "/" + UUID.randomUUID() + "." + extension;
  }
}
