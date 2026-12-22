package com.ssafy.market.file.domain;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class FileInsertCommand {
  private Long id;
  private long ownerId;
  private String purpose;
  private String storageKey;
  private String mimeType;
  private long byteSize;

  public FileInsertCommand(
      long ownerId, String purpose, String storageKey, String mimeType, long byteSize) {
    this.ownerId = ownerId;
    this.purpose = purpose;
    this.storageKey = storageKey;
    this.mimeType = mimeType;
    this.byteSize = byteSize;
  }
}
