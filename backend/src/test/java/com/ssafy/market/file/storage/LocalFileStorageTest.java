package com.ssafy.market.file.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.file.error.FileErrorCode;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LocalFileStorageTest {

  @TempDir Path tempDir;

  @Test
  void savesLoadsAndDeletesFilesSafely() {
    LocalFileStorage storage = new LocalFileStorage(tempDir.toString());
    byte[] payload = new byte[] {1, 2, 3, 4};

    storage.save("2026/12/22/sample.jpg", payload);
    assertThat(storage.load("2026/12/22/sample.jpg")).isEqualTo(payload);

    storage.deleteQuietly("2026/12/22/sample.jpg");
    assertThatThrownBy(() -> storage.load("2026/12/22/sample.jpg"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(FileErrorCode.FILE_NOT_FOUND);
  }

  @Test
  void blocksPathTraversalAttempts() {
    LocalFileStorage storage = new LocalFileStorage(tempDir.toString());

    assertThatThrownBy(() -> storage.save("../escape.jpg", new byte[] {1}))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(FileErrorCode.FILE_STORAGE_UNAVAILABLE);

    assertThatThrownBy(() -> storage.load("../escape.jpg"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(FileErrorCode.FILE_STORAGE_UNAVAILABLE);
  }
}
