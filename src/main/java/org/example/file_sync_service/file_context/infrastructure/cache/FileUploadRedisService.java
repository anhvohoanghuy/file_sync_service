package org.example.file_sync_service.file_context.infrastructure.cache;

import java.time.Duration;
import org.example.file_sync_service.file_context.application.port.UploadTimeoutPort;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class FileUploadRedisService implements UploadTimeoutPort {

  static final String UPLOAD_TIMEOUT_KEY_PREFIX = "file-upload:timeout:";
  private static final Duration UPLOAD_TIMEOUT = Duration.ofMinutes(10);

  private final StringRedisTemplate redisTemplate;

  public void addOrRefreshUploadTimeout(UUID fileUploadId) {
    String uploadId = fileUploadId.toString();
    redisTemplate
        .opsForValue()
        .set(timeoutKey(fileUploadId), uploadId, UPLOAD_TIMEOUT);
  }

  public void removeUploadTimeout(UUID fileUploadId) {
    redisTemplate.delete(timeoutKey(fileUploadId));
  }

  @Override public boolean isActive(UUID id) {return Boolean.TRUE.equals(redisTemplate.hasKey(timeoutKey(id)));}

  Optional<UUID> extractFileUploadId(String expiredKey) {
    if (expiredKey == null || !expiredKey.startsWith(UPLOAD_TIMEOUT_KEY_PREFIX)) {
      return Optional.empty();
    }

    try {
      return Optional.of(
          UUID.fromString(expiredKey.substring(UPLOAD_TIMEOUT_KEY_PREFIX.length())));
    } catch (IllegalArgumentException exception) {
      return Optional.empty();
    }
  }

  private String timeoutKey(UUID fileUploadId) {
    return UPLOAD_TIMEOUT_KEY_PREFIX + fileUploadId;
  }
}
