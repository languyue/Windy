package com.zj.master.rest;

import com.zj.contract.model.rpc.LocalArtifactUploadResult;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.master.service.LocalArtifactService;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import java.io.File;
import java.util.Objects;

/**
 * master 内置制品库：client 构建完成后上传制品、部署时下载制品。
 *
 * <p>上传使用原始二进制请求体，避免受 multipart 大小限制影响。</p>
 */
@RestController
@RequestMapping("/v1/devops/artifact")
public class LocalArtifactRest {

  private final LocalArtifactService localArtifactService;

  public LocalArtifactRest(LocalArtifactService localArtifactService) {
    this.localArtifactService = localArtifactService;
  }

  @PostMapping("/local/upload")
  public ResponseMeta<LocalArtifactUploadResult> upload(
      @RequestParam(value = "serviceName", required = false) String serviceName,
      @RequestParam(value = "fileName", required = false) String fileName,
      @RequestParam(value = "digest", required = false) String digest,
      HttpServletRequest request) {
    return new ResponseMeta<>(ErrorCode.SUCCESS,
        localArtifactService.save(serviceName, fileName, digest, request));
  }

  @GetMapping("/local/download/{serviceName}/{key}/{fileName:.+}")
  public ResponseEntity<?> download(@PathVariable("serviceName") String serviceName,
      @PathVariable("key") String key, @PathVariable("fileName") String fileName) {
    File file = localArtifactService.resolveDownloadFile(serviceName, key, fileName);
    if (Objects.isNull(file)) {
      return ResponseEntity.notFound().build();
    }
    return ResponseEntity.ok()
        .contentType(MediaType.APPLICATION_OCTET_STREAM)
        .header(HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.builder("attachment").filename(file.getName()).build().toString())
        .contentLength(file.length())
        .body(new FileSystemResource(file));
  }
}
