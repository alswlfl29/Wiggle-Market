package com.ssafy.market.batch.service;

import com.ssafy.market.batch.domain.TicketingLogCursor;
import com.ssafy.market.batch.domain.TicketingLogSource;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.EnumMap;
import java.util.Map;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

public class TicketingLogCheckpointStore {

  private static final String CHECKPOINT_FILE_NAME = "checkpoint.json";
  private static final TypeReference<Map<TicketingLogSource, TicketingLogCursor>> MAP_TYPE =
      new TypeReference<>() {};

  private final Path outputDir;
  private final JsonMapper jsonMapper;

  public TicketingLogCheckpointStore(Path outputDir, JsonMapper jsonMapper) {
    this.outputDir = outputDir;
    this.jsonMapper = jsonMapper;
  }

  public Map<TicketingLogSource, TicketingLogCursor> load() {
    Path file = outputDir.resolve(CHECKPOINT_FILE_NAME);
    if (!Files.exists(file)) {
      return new EnumMap<>(TicketingLogSource.class);
    }
    try {
      String content = Files.readString(file);
      if (content.isBlank()) {
        return new EnumMap<>(TicketingLogSource.class);
      }
      Map<TicketingLogSource, TicketingLogCursor> loaded = jsonMapper.readValue(content, MAP_TYPE);
      EnumMap<TicketingLogSource, TicketingLogCursor> result =
          new EnumMap<>(TicketingLogSource.class);
      if (loaded != null) {
        result.putAll(loaded);
      }
      return result;
    } catch (IOException e) {
      throw new UncheckedIOException("Failed to read ticketing batch checkpoint", e);
    }
  }

  public void save(Map<TicketingLogSource, TicketingLogCursor> cursors) {
    try {
      Files.createDirectories(outputDir);
      Path target = outputDir.resolve(CHECKPOINT_FILE_NAME);
      Path temp = outputDir.resolve(CHECKPOINT_FILE_NAME + ".tmp");
      String json = jsonMapper.writerWithDefaultPrettyPrinter().writeValueAsString(cursors);
      Files.writeString(temp, json + System.lineSeparator());
      try {
        Files.move(
            temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
      } catch (AtomicMoveNotSupportedException ignored) {
        Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
      }
    } catch (IOException e) {
      throw new UncheckedIOException("Failed to write ticketing batch checkpoint", e);
    }
  }
}
