package com.ssafy.market.file.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

class ImageBinaryValidatorTest {

  private final ImageBinaryValidator validator = new ImageBinaryValidator();

  @Test
  void acceptsValidJpegAndPngAndIgnoresSpoofedExtensionOrContentType() throws Exception {
    byte[] jpeg = createSampleImage("jpg");
    byte[] png = createSampleImage("png");

    MockMultipartFile jpegFile = new MockMultipartFile("file", "photo.jpg", "image/jpeg", jpeg);
    ImageBinaryValidator.ValidatedImage validatedJpeg = validator.validate(jpegFile);
    assertThat(validatedJpeg.mimeType()).isEqualTo("image/jpeg");
    assertThat(validatedJpeg.extension()).isEqualTo("jpg");
    assertThat(validatedJpeg.bytes()).isEqualTo(jpeg);

    MockMultipartFile disguisedPng = new MockMultipartFile("file", "photo.jpg", "image/jpeg", png);
    ImageBinaryValidator.ValidatedImage validatedPng = validator.validate(disguisedPng);
    assertThat(validatedPng.mimeType()).isEqualTo("image/png");
    assertThat(validatedPng.extension()).isEqualTo("png");
  }

  @Test
  void rejectsSpoofedFormatsAndCorruptedHeaders() {
    MockMultipartFile textAsJpg =
        new MockMultipartFile(
            "file", "fake.jpg", "image/jpeg", "not an image".getBytes(StandardCharsets.UTF_8));
    assertThatThrownBy(() -> validator.validate(textAsJpg))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.UNSUPPORTED_MEDIA_TYPE);

    byte[] gifHeader = "GIF89a\u0001\u0000\u0001\u0000".getBytes(StandardCharsets.ISO_8859_1);
    MockMultipartFile gifAsPng = new MockMultipartFile("file", "fake.png", "image/png", gifHeader);
    assertThatThrownBy(() -> validator.validate(gifAsPng))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.UNSUPPORTED_MEDIA_TYPE);

    byte[] fakeJpegMagic = new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00, 0x11, 0x22};
    MockMultipartFile spoofedMagic =
        new MockMultipartFile("file", "magic.jpg", "image/jpeg", fakeJpegMagic);
    assertThatThrownBy(() -> validator.validate(spoofedMagic))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.UNSUPPORTED_MEDIA_TYPE);
  }

  @Test
  void enforcesEmptyAndExactFiveMiBBoundary() throws Exception {
    MockMultipartFile empty = new MockMultipartFile("file", "empty.png", "image/png", new byte[0]);
    assertThatThrownBy(() -> validator.validate(empty))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.INVALID_INPUT);

    byte[] basePng = createSampleImage("png");
    byte[] exactFiveMiB = Arrays.copyOf(basePng, (int) ImageBinaryValidator.MAX_FILE_BYTES);
    MockMultipartFile exactLimit =
        new MockMultipartFile("file", "exact.png", "image/png", exactFiveMiB);
    ImageBinaryValidator.ValidatedImage validated = validator.validate(exactLimit);
    assertThat(validated.mimeType()).isEqualTo("image/png");
    assertThat(validated.bytes()).hasSize((int) ImageBinaryValidator.MAX_FILE_BYTES);

    byte[] overLimitBytes = Arrays.copyOf(basePng, (int) ImageBinaryValidator.MAX_FILE_BYTES + 1);
    MockMultipartFile overLimit =
        new MockMultipartFile("file", "over.png", "image/png", overLimitBytes);
    assertThatThrownBy(() -> validator.validate(overLimit))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.FILE_TOO_LARGE);

    MultipartFile spoofedSmallSizeHeader =
        new MockMultipartFile("file", "spoof.png", "image/png", overLimitBytes) {
          @Override
          public long getSize() {
            return 100L;
          }

          @Override
          public InputStream getInputStream() {
            return new ByteArrayInputStream(overLimitBytes);
          }
        };
    assertThatThrownBy(() -> validator.validate(spoofedSmallSizeHeader))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.FILE_TOO_LARGE);
  }

  static byte[] createSampleImage(String format) throws IOException {
    BufferedImage image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
    image.setRGB(0, 0, 0xFFAA00);
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    boolean written = ImageIO.write(image, format, out);
    assertThat(written).isTrue();
    return out.toByteArray();
  }
}
