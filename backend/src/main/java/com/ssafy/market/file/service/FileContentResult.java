package com.ssafy.market.file.service;

public record FileContentResult(
    byte[] bytes, String mimeType, long byteSize, boolean publicAttachment) {}
