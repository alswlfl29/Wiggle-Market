package com.ssafy.market.file.controller;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.PublicApi;
import com.ssafy.market.common.dto.FileSummaryResponse;
import com.ssafy.market.file.service.FileContentResult;
import com.ssafy.market.file.service.FileService;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/files")
@Profile("!bootstrap")
@RequiredArgsConstructor
public class FileController {

  private final FileService fileService;

  @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public ResponseEntity<FileSummaryResponse> upload(
      @RequestPart(name = "file", required = false) MultipartFile file,
      @RequestParam(name = "purpose", required = false) String purpose,
      HttpServletRequest request) {
    AuthenticatedMember member =
        (AuthenticatedMember) request.getAttribute(MemberAuthInterceptor.MEMBER_ATTRIBUTE);
    FileSummaryResponse response = fileService.upload(member, file, purpose);
    return ResponseEntity.created(URI.create(response.contentUrl())).body(response);
  }

  @GetMapping("/{fileId}/content")
  @PublicApi(optionalAuth = true)
  public ResponseEntity<byte[]> getContent(
      @PathVariable("fileId") String fileId, HttpServletRequest request) {
    AuthenticatedMember member =
        (AuthenticatedMember) request.getAttribute(MemberAuthInterceptor.MEMBER_ATTRIBUTE);
    FileContentResult content = fileService.getContent(fileId, member);
    String cacheControl =
        content.publicAttachment() && member == null ? "public, max-age=60" : "no-store";
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(content.mimeType()))
        .contentLength(content.byteSize())
        .header("X-Content-Type-Options", "nosniff")
        .header("Cache-Control", cacheControl)
        .body(content.bytes());
  }
}
