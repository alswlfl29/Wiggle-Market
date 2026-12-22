package com.ssafy.market.file.service;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

@Component
public class ImageBinaryValidator {

  public static final long MAX_FILE_BYTES = 5L * 1024 * 1024;
  private static final int READ_BUFFER_SIZE = 8192;

  private static final byte[] PNG_SIGNATURE =
      new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};

  public ValidatedImage validate(MultipartFile file) {
    if (file == null || file.isEmpty()) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          CommonErrorCode.INVALID_INPUT.defaultMessage(),
          List.of(new FieldErrorItem("file", "REQUIRED", "이미지 파일은 필수입니다.")));
    }
    if (file.getSize() > MAX_FILE_BYTES) {
      throw new ApiException(CommonErrorCode.FILE_TOO_LARGE);
    }

    byte[] bytes = readBoundedBytes(file);
    if (bytes.length == 0) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          CommonErrorCode.INVALID_INPUT.defaultMessage(),
          List.of(new FieldErrorItem("file", "REQUIRED", "이미지 파일은 필수입니다.")));
    }

    DetectedFormat detected = detectBySignature(bytes);
    if (detected == null || !matchesDecodedImageHeader(bytes, detected)) {
      throw new ApiException(
          CommonErrorCode.UNSUPPORTED_MEDIA_TYPE, "JPEG 또는 PNG 형식의 실제 이미지 파일만 업로드할 수 있습니다.");
    }

    return new ValidatedImage(detected.mimeType, detected.extension, bytes);
  }

  private byte[] readBoundedBytes(MultipartFile file) {
    try (InputStream inputStream = file.getInputStream();
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
      byte[] buffer = new byte[READ_BUFFER_SIZE];
      long total = 0L;
      int read;
      while ((read = inputStream.read(buffer)) != -1) {
        total += read;
        if (total > MAX_FILE_BYTES) {
          throw new ApiException(CommonErrorCode.FILE_TOO_LARGE);
        }
        outputStream.write(buffer, 0, read);
      }
      return outputStream.toByteArray();
    } catch (IOException ex) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          CommonErrorCode.INVALID_INPUT.defaultMessage(),
          List.of(new FieldErrorItem("file", "INVALID_VALUE", "업로드된 파일을 읽을 수 없습니다.")));
    }
  }

  private DetectedFormat detectBySignature(byte[] bytes) {
    if (isJpegSignature(bytes)) {
      return DetectedFormat.JPEG;
    }
    if (isPngSignature(bytes)) {
      return DetectedFormat.PNG;
    }
    return null;
  }

  private boolean isJpegSignature(byte[] bytes) {
    return bytes.length >= 3
        && (bytes[0] & 0xFF) == 0xFF
        && (bytes[1] & 0xFF) == 0xD8
        && (bytes[2] & 0xFF) == 0xFF;
  }

  private boolean isPngSignature(byte[] bytes) {
    if (bytes.length < PNG_SIGNATURE.length) {
      return false;
    }
    for (int i = 0; i < PNG_SIGNATURE.length; i++) {
      if (bytes[i] != PNG_SIGNATURE[i]) {
        return false;
      }
    }
    return true;
  }

  private boolean matchesDecodedImageHeader(byte[] bytes, DetectedFormat expected) {
    try (ImageInputStream imageInputStream =
        ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
      if (imageInputStream == null) {
        return false;
      }
      Iterator<ImageReader> readers = ImageIO.getImageReaders(imageInputStream);
      if (!readers.hasNext()) {
        return false;
      }
      ImageReader reader = readers.next();
      try {
        String formatName = reader.getFormatName();
        if (formatName == null) {
          return false;
        }
        String normalized = formatName.trim().toLowerCase(Locale.ROOT);
        if (!expected.matchesFormatName(normalized)) {
          return false;
        }
        reader.setInput(imageInputStream, true, true);
        int width = reader.getWidth(0);
        int height = reader.getHeight(0);
        return width > 0 && height > 0;
      } finally {
        reader.dispose();
      }
    } catch (IOException | RuntimeException ex) {
      return false;
    }
  }

  private enum DetectedFormat {
    JPEG("image/jpeg", "jpg"),
    PNG("image/png", "png");

    private final String mimeType;
    private final String extension;

    DetectedFormat(String mimeType, String extension) {
      this.mimeType = mimeType;
      this.extension = extension;
    }

    private boolean matchesFormatName(String normalizedFormatName) {
      return switch (this) {
        case JPEG -> "jpeg".equals(normalizedFormatName) || "jpg".equals(normalizedFormatName);
        case PNG -> "png".equals(normalizedFormatName);
      };
    }
  }

  public record ValidatedImage(String mimeType, String extension, byte[] bytes) {}
}
