package com.ssafy.market.file.storage;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.file.error.FileErrorCode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!bootstrap")
public class LocalFileStorage implements FileStorage {

  private static final Logger log = LoggerFactory.getLogger(LocalFileStorage.class);

  private final Path rootDirectory;

  public LocalFileStorage(@Value("${app.file.storage-dir:./data/uploads}") String storageDir) {
    if (storageDir == null || storageDir.isBlank()) {
      throw new IllegalStateException("app.file.storage-dir must not be blank");
    }
    this.rootDirectory = Path.of(storageDir).toAbsolutePath().normalize();
  }

  @Override
  public void save(String storageKey, byte[] content) {
    Path target = resolveSafePath(storageKey);
    try {
      Path parent = target.getParent();
      if (parent != null) {
        Files.createDirectories(parent);
      }
      Files.write(target, content, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
    } catch (IOException ex) {
      log.error("Failed to write file to local storage: key={}", storageKey, ex);
      throw new ApiException(FileErrorCode.FILE_STORAGE_UNAVAILABLE);
    }
  }

  @Override
  public byte[] load(String storageKey) {
    Path target = resolveSafePath(storageKey);
    if (!Files.exists(target) || !Files.isRegularFile(target)) {
      throw new ApiException(FileErrorCode.FILE_NOT_FOUND);
    }
    try {
      return Files.readAllBytes(target);
    } catch (NoSuchFileException ex) {
      throw new ApiException(FileErrorCode.FILE_NOT_FOUND);
    } catch (IOException ex) {
      log.error("Failed to read file from local storage: key={}", storageKey, ex);
      throw new ApiException(FileErrorCode.FILE_STORAGE_UNAVAILABLE);
    }
  }

  @Override
  public void deleteQuietly(String storageKey) {
    if (storageKey == null || storageKey.isBlank()) {
      return;
    }
    try {
      Path target = resolveSafePath(storageKey);
      Files.deleteIfExists(target);
    } catch (RuntimeException | IOException ex) {
      log.warn("Failed to clean up file from local storage: key={}", storageKey);
    }
  }

  private Path resolveSafePath(String storageKey) {
    if (storageKey == null || storageKey.isBlank()) {
      throw new ApiException(FileErrorCode.FILE_STORAGE_UNAVAILABLE);
    }
    Path candidate = rootDirectory.resolve(storageKey).normalize();
    if (!candidate.startsWith(rootDirectory) || candidate.equals(rootDirectory)) {
      throw new ApiException(FileErrorCode.FILE_STORAGE_UNAVAILABLE);
    }
    return candidate;
  }
}
