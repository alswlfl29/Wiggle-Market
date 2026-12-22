package com.ssafy.market.file.domain;

import java.time.LocalDateTime;

public record StoredFileRecord(
    long id,
    long ownerId,
    String purpose,
    String storageKey,
    String mimeType,
    long byteSize,
    LocalDateTime createdAt) {}
