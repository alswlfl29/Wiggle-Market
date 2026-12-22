package com.ssafy.market.batch.service;

import com.ssafy.market.batch.domain.TicketingBatchRunRecord;
import com.ssafy.market.batch.domain.TicketingLogEntry;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import tools.jackson.databind.json.JsonMapper;

public class TicketingLogFileStore {

  private static final String RUN_HISTORY_FILE = "batch-runs.jsonl";
  private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE;

  private final Path outputDir;
  private final JsonMapper jsonMapper;

  public TicketingLogFileStore(Path outputDir, JsonMapper jsonMapper) {
    this.outputDir = outputDir;
    this.jsonMapper = jsonMapper;
  }

  public void appendEntries(LocalDate partitionDate, List<TicketingLogEntry> entries) {
    if (entries.isEmpty()) {
      return;
    }
    StringBuilder builder = new StringBuilder();
    for (TicketingLogEntry entry : entries) {
      builder.append(jsonMapper.writeValueAsString(entry)).append('\n');
    }
    Path file = outputDir.resolve("ticketing-logs-" + DATE_FORMAT.format(partitionDate) + ".jsonl");
    appendText(file, builder.toString());
  }

  public void appendRunRecord(TicketingBatchRunRecord record) {
    String line = jsonMapper.writeValueAsString(record) + "\n";
    appendText(outputDir.resolve(RUN_HISTORY_FILE), line);
  }

  private void appendText(Path file, String content) {
    try {
      Files.createDirectories(outputDir);
      Files.writeString(
          file,
          content,
          StandardCharsets.UTF_8,
          StandardOpenOption.CREATE,
          StandardOpenOption.WRITE,
          StandardOpenOption.APPEND);
    } catch (IOException e) {
      throw new UncheckedIOException("Failed to append ticketing batch output: " + file, e);
    }
  }
}
