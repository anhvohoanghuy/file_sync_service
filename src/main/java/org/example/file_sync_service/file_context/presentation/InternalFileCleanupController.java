package org.example.file_sync_service.file_context.presentation;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import org.example.file_sync_service.file_context.application.service.AccountCleanupService;
@RestController @RequiredArgsConstructor @RequestMapping("/internal/files/users")
public class InternalFileCleanupController {
 private final AccountCleanupService cleanup;
 @PostMapping("/{id}/drain") public ResponseEntity<Void> drain(@PathVariable UUID id){cleanup.drain(id);return ResponseEntity.noContent().build();}
 @DeleteMapping("/{id}")public ResponseEntity<Void> purge(@PathVariable UUID id){cleanup.purge(id);return ResponseEntity.noContent().build();}
}