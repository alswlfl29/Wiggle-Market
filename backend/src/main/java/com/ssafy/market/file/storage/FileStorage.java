package com.ssafy.market.file.storage;

public interface FileStorage {

  void save(String storageKey, byte[] content);

  byte[] load(String storageKey);

  void deleteQuietly(String storageKey);
}
