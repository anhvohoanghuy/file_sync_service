package org.example.file_sync_service.file_context.infrastructure.cache;

import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.file_sync_service.file_context.application.service.FileService;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class UploadSessionExpirationListener implements MessageListener {

  private final FileUploadRedisService fileUploadRedisService;
  private final FileService fileService;

  @Override
  public void onMessage(Message message, byte[] pattern) {
    String expiredKey = new String(message.getBody(), StandardCharsets.UTF_8);

    fileUploadRedisService
        .extractFileUploadId(expiredKey)
        .ifPresent(
            fileUploadId -> {
              try {
                fileService.abortMultipartUploadTimeOut(fileUploadId);
              } catch (RuntimeException exception) {
                log.error(
                    "Failed to abort timed-out multipart upload {}", fileUploadId, exception);
              }
            });
  }
}
