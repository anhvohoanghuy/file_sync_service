package org.example.file_sync_service.file_context.presentation;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import io.github.anhvohoanghuy.identityauth.auth.infrastructure.security.CustomUserDetails;
import org.example.file_sync_service.file_context.application.dto.FileMetadataResponse;
import org.example.file_sync_service.file_context.application.service.FileQueryService;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/files") @RequiredArgsConstructor
public class FileQueryController {
 private final FileQueryService query;
 @GetMapping public List<FileMetadataResponse> list(@AuthenticationPrincipal CustomUserDetails p){return query.list(id(p));}
 @GetMapping("/{id}") public FileMetadataResponse get(@AuthenticationPrincipal CustomUserDetails p,@PathVariable UUID id){return query.get(id(p),id);}
 @GetMapping("/{id}/download") public ResponseEntity<InputStreamResource> download(@AuthenticationPrincipal CustomUserDetails p,@PathVariable UUID id){
   var d=query.download(id(p),id);return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM).contentLength(d.size()).header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(d.fileName(),StandardCharsets.UTF_8).build().toString()).body(new InputStreamResource(d.content()));
 }
 @DeleteMapping("/{id}") public ResponseEntity<Void> delete(@AuthenticationPrincipal CustomUserDetails p,@PathVariable UUID id){query.delete(id(p),id);return ResponseEntity.noContent().build();}
 private UUID id(CustomUserDetails p){return p==null?null:p.getId();}
}
