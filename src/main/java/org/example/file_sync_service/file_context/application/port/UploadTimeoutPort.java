package org.example.file_sync_service.file_context.application.port;
import java.util.UUID;
public interface UploadTimeoutPort {
 void addOrRefreshUploadTimeout(UUID id);
 void removeUploadTimeout(UUID id);
 boolean isActive(UUID id);
}
